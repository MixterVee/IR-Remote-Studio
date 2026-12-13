package com.mixtervee.irstudio;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Offline graphical controller with phone and supported USB IR transmission. */
public final class GraphicalRemoteDialog extends Dialog {
    private final Activity host;
    private final InstalledIconPacks iconPacks;
    private List<IrplusCodec.Item> items;
    private final List<IrplusCodec.Remote> library;
    private int revision;
    private final ConsumerIrManager emitter;
    private final SharedPreferences preferences;
    private volatile String data;
    private String styleKey;
    private volatile boolean texturePreviewActive;
    private volatile int usbEpoch;
    private boolean usbBurstActive;
    private final UsbTapQueue<IrplusCodec.Signal> usbTaps = new UsbTapQueue<>(6, 1500, android.os.SystemClock::elapsedRealtime);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService inspectionWorker = Executors.newSingleThreadExecutor();
    private WebView web;
    private volatile boolean closed;
    private boolean busy, dedicated, usbTransmit, receiverRegistered;
    private int originalOrientation;
    private boolean orientationOwned;
    private boolean usbConnected, usbPermitted;
    private final android.content.BroadcastReceiver usbEvents=new android.content.BroadcastReceiver(){
        @Override public void onReceive(Context context,android.content.Intent intent){
            String action=intent.getAction();
            if(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)
                    ||android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)){
                if(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) cancelUsbTaps();
                refreshTransmitter();
                // Some vendor ROMs update enumeration just after broadcasting.
                if(web!=null)web.postDelayed(()->refreshTransmitter(),200);
            }
        }
    };
    private int selectedRemote;
    private final int remoteCount;
    private final RemoteSwitch remoteSwitch;

    public interface RemoteSwitch {
        void select(int index, boolean fullscreen);
    }

    public GraphicalRemoteDialog(Activity host, IrplusCodec.Remote remote, boolean forceFullscreen,
                                 List<IrplusCodec.Remote> library, int selectedRemote,
                                 RemoteSwitch remoteSwitch) {
        super(host, android.R.style.Theme_Material_NoActionBar);
        this.host = host;
        this.iconPacks = new InstalledIconPacks(host);
        this.library = new ArrayList<>(library);
        this.remoteCount = library.size();
        this.remoteSwitch = remoteSwitch;
        this.emitter = (ConsumerIrManager) host.getSystemService(Context.CONSUMER_IR_SERVICE);
        this.preferences = host.getSharedPreferences("remote_mode", Context.MODE_PRIVATE);
        originalOrientation=host.getRequestedOrientation();
        usbTransmit=TransmitterSettings.useUsb(host);
        prepareRemote(selectedRemote, forceFullscreen || preferences.getBoolean("dedicated", true));
    }

    private void prepareRemote(int index, boolean fullscreen) {
        IrplusCodec.Remote remote = library.get(index);
        List<IrplusCodec.Item> nextItems = new ArrayList<>(remote.items);
        int nextRevision = revision + 1;
        try {
            JSONObject obj = new JSONObject();
            String manufacturer = remote.manufacturer.trim();
            String model = remote.model.trim();
            String name = remote.displayName();
            if (!model.isEmpty() && manufacturer.toLowerCase(java.util.Locale.ROOT)
                    .endsWith(" " + model.toLowerCase(java.util.Locale.ROOT))) name = manufacturer;
            obj.put("name", name);
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(
                    IrplusCodec.write(remote).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String nextStyleKey = "style_" + android.util.Base64.encodeToString(digest,
                    android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
            obj.put("style", preferences.getString(nextStyleKey, ""));
            obj.put("dedicated", fullscreen);
            obj.put("revision", nextRevision);
            obj.put("appAppearance", preferences.getString("app_appearance_v1", "graphite"));
            obj.put("previewEdge", preferences.getString("preview_edge_v1", "bottom"));
            float previewX = preferences.getFloat("preview_x_v2", 0.5f);
            float previewY = preferences.getFloat("preview_y_v2",
                    "top".equals(preferences.getString("preview_edge_v1", "bottom")) ? 0f : 1f);
            obj.put("previewX", Float.isFinite(previewX) ? Math.max(0f, Math.min(1f, previewX)) : 0.5f);
            obj.put("previewY", Float.isFinite(previewY) ? Math.max(0f, Math.min(1f, previewY)) : 1f);
            obj.put("emitter", emitter != null && emitter.hasIrEmitter());
            obj.put("usbTransmit",usbTransmit);
            obj.put("txMode",TransmitterSettings.mode(host));
            JSONArray list = new JSONArray();
            for (int i = 0; i < nextItems.size(); i++) {
                IrplusCodec.Item item = nextItems.get(i);
                JSONObject row = new JSONObject();
                row.put("id", i);
                row.put("label", item.label);
                row.put("span", item.span);
                row.put("space", item.space);
                row.put("learned", !item.space && !item.prontoHex.isEmpty());
                list.put(row);
            }
            obj.put("items", list);
            obj.put("selectedRemote", index);
            obj.put("pickerPrefs", preferences.getString("picker_tiles_v1", "{}"));
            JSONArray remotes = new JSONArray();
            for (int i = 0; i < library.size(); i++) {
                IrplusCodec.Remote entry = library.get(i);
                JSONObject info = new JSONObject();
                info.put("index", i);
                byte[] entryDigest = java.security.MessageDigest.getInstance("SHA-256").digest(
                        IrplusCodec.write(entry).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                info.put("key", android.util.Base64.encodeToString(entryDigest,
                        android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE));
                String brand = entry.manufacturer.trim(), modelName = entry.model.trim();
                String title = entry.displayName();
                if (!modelName.isEmpty() && brand.toLowerCase(java.util.Locale.ROOT)
                        .endsWith(" " + modelName.toLowerCase(java.util.Locale.ROOT))) title = brand;
                info.put("name", title);
                int count = 0, learned = 0;
                for (IrplusCodec.Item item : entry.items) {
                    if (item.space) continue;
                    count++;
                    if (!item.prontoHex.isEmpty()) learned++;
                }
                info.put("count", count);
                info.put("learned", learned);
                remotes.put(info);
            }
            obj.put("remotes", remotes);
            String nextData = obj.toString();
            items = nextItems;
            styleKey = nextStyleKey;
            texturePreviewActive = false;
            selectedRemote = index;
            revision = nextRevision;
            data = nextData;
        } catch (Exception e) {
            throw new IllegalStateException("Could not prepare graphical remote", e);
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        android.content.IntentFilter usbFilter=new android.content.IntentFilter();
        usbFilter.addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED);
        usbFilter.addAction(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_DETACHED);
        if(android.os.Build.VERSION.SDK_INT>=33)host.registerReceiver(usbEvents,usbFilter,Context.RECEIVER_NOT_EXPORTED);
        else host.registerReceiver(usbEvents,usbFilter);
        receiverRegistered=true;
        web = new WebView(host);
        web.setBackgroundColor(0xff1a232e);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return true;
            }
        });
        // Only the bundled, offline HTML is loaded. The bridge accepts indexes, not arbitrary IR.
        web.addJavascriptInterface(new Bridge(), "Studio");
        setContentView(web, new ViewGroup.LayoutParams(-1, -1));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            web.setOnApplyWindowInsetsListener((view, insets) -> {
                publishHeaderInsets(insets);
                return insets;
            });
            web.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> publishHeaderInsets(web == null ? null : web.getRootWindowInsets()));
        }
        if (getWindow() != null) getWindow().setLayout(-1, -1);
        try (java.io.InputStream stream = host.getAssets().open("graphical_remote.html");
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = stream.read(buffer)) != -1) output.write(buffer, 0, n);
            web.loadDataWithBaseURL(null, output.toString("UTF-8"), "text/html", "UTF-8", null);
        } catch (Exception error) {
            Toast.makeText(host, "Could not open graphical remote: " + error.getMessage(), Toast.LENGTH_LONG).show();
            dismiss();
        }
    }

    /** Extend the remote surface behind a display cutout; give the HTML safe geometry in CSS pixels. */
    private void publishHeaderInsets(android.view.WindowInsets insets) {
        if (closed || web == null) return;
        int top=0, left=0, right=0, cutLeft=0, cutRight=0, cutBottom=0, bottom=0, gestureBottom=0;
        boolean reversed=dedicated&&orientationOwned;
        float density=host.getResources().getDisplayMetrics().density;
        if (dedicated && insets != null && android.os.Build.VERSION.SDK_INT >= 28) {
            android.view.DisplayCutout cutout=insets.getDisplayCutout();
            if (cutout != null) {
                bottom=(int)Math.ceil(cutout.getSafeInsetBottom()/density);
                top=(int)Math.ceil(cutout.getSafeInsetTop()/density);
                left=(int)Math.ceil(cutout.getSafeInsetLeft()/density);
                right=(int)Math.ceil(cutout.getSafeInsetRight()/density);
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.graphics.Rect r=cutout.getBoundingRectTop();
                    if (!r.isEmpty()) {
                        int[] location=new int[2];web.getLocationOnScreen(location);
                        cutLeft=(int)Math.floor((r.left-location[0])/density);
                        cutRight=(int)Math.ceil((r.right-location[0])/density);
                        cutBottom=Math.max(0,(int)Math.ceil((r.bottom-location[1])/density));
                    }
                }
            }
            if(android.os.Build.VERSION.SDK_INT>=29){
                gestureBottom=(int)Math.ceil(insets.getMandatorySystemGestureInsets().bottom/density);
            }
        }
        web.evaluateJavascript("if(window.studioHeaderInsets)window.studioHeaderInsets("
                +top+","+left+","+right+","+cutLeft+","+cutRight+","+cutBottom+","+bottom+","+gestureBottom+","+(reversed?1:0)+")",null);
    }

    @SuppressWarnings("deprecation")
    private void applyDedicated(boolean enabled) {
        dedicated = enabled;
        android.view.Window window = getWindow();
        if (window == null || closed) return;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.view.WindowManager.LayoutParams params=window.getAttributes();
            int mode=enabled?android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    :android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            if(params.layoutInDisplayCutoutMode!=mode){params.layoutInDisplayCutoutMode=mode;window.setAttributes(params);}
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(!enabled);
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                if (enabled) {
                    controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(android.view.WindowInsets.Type.systemBars());
                } else {
                    controller.show(android.view.WindowInsets.Type.systemBars());
                }
            }
        } else {
            window.getDecorView().setSystemUiVisibility(enabled
                    ? android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    : 0);
        }
        if (enabled) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updateRotation();
        if(web!=null && android.os.Build.VERSION.SDK_INT>=28) {
            web.requestApplyInsets();
            web.post(() -> {if(web!=null)publishHeaderInsets(web.getRootWindowInsets());});
        }
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && dedicated && !closed) applyDedicated(true);
        if(focus&&!closed)refreshTransmitter();
    }

    @Override public void onBackPressed() {
        if (web != null && !closed) {
            web.evaluateJavascript("window.studioHandleBack()", null);
        } else super.onBackPressed();
    }

    private void status(String message) {
        if (!closed && web != null)
            web.evaluateJavascript("window.studioStatus(" + JSONObject.quote(message) + ")", null);
    }

    private android.hardware.usb.UsbManager usbManager(){
        return (android.hardware.usb.UsbManager)host.getSystemService(Context.USB_SERVICE);
    }
    private void publishTransmitter(){
        if(closed||web==null)return;
        web.evaluateJavascript("if(window.studioTransmitter)window.studioTransmitter("+usbTransmit+","
                +JSONObject.quote(TransmitterSettings.mode(host))+","+usbConnected+","+usbPermitted+")",null);
    }
    private void updateRotation(){
        if(closed||host.isFinishing())return;
        boolean flip=TransmitterPolicy.rotate(TransmitterSettings.mode(host),
                TransmitterSettings.device(host)!=null,TransmitterSettings.rotate(host),dedicated);
        if(flip){
            if(!orientationOwned){originalOrientation=host.getRequestedOrientation();orientationOwned=true;}
            if(host.getRequestedOrientation()!=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT)
                host.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);
        }else if(orientationOwned){
            orientationOwned=false;
            if(host.getRequestedOrientation()!=originalOrientation)host.setRequestedOrientation(originalOrientation);
        }
    }
    public void refreshTransmitter(){
        if(closed)return;
        android.hardware.usb.UsbManager manager=usbManager();
        android.hardware.usb.UsbDevice device=OcrustarUsbLearner.findD552(manager);
        usbConnected=device!=null;usbPermitted=usbConnected&&manager.hasPermission(device);
        usbTransmit=TransmitterPolicy.useUsb(TransmitterSettings.mode(host),usbConnected);
        publishTransmitter();updateRotation();
        if(web!=null&&android.os.Build.VERSION.SDK_INT>=28)publishHeaderInsets(web.getRootWindowInsets());
    }
    private void chooseTransmitter(){
        if(closed||busy)return;
        android.hardware.usb.UsbManager manager=usbManager();
        android.hardware.usb.UsbDevice dongle=OcrustarUsbLearner.findD552(manager);
        final String[] modes={"auto","phone","usb"};
        String selected=TransmitterSettings.mode(host);
        android.widget.LinearLayout content=new android.widget.LinearLayout(host);content.setOrientation(1);
        int pad=(int)(20*host.getResources().getDisplayMetrics().density);
        content.setPadding(pad,pad/2,pad,pad/2);
        android.widget.RadioGroup choices=new android.widget.RadioGroup(host);
        String[] names={"Automatic — prefer connected Ocrustar","Phone built-in IR","Ocrustar USB-C only"};
        for(int i=0;i<modes.length;i++){
            android.widget.RadioButton b=new android.widget.RadioButton(host);b.setId(100+i);b.setText(names[i]);choices.addView(b);
            if(modes[i].equals(selected))choices.check(b.getId());
        }
        content.addView(choices);
        android.widget.CheckBox rotate=new android.widget.CheckBox(host);
        rotate.setText("Rotate 180° in fullscreen when using Ocrustar");rotate.setChecked(TransmitterSettings.rotate(host));content.addView(rotate);
        android.widget.TextView info=new android.widget.TextView(host);
        info.setText(dongle==null?"Ocrustar not connected":manager.hasPermission(dongle)?"Ocrustar connected · USB access granted":"Ocrustar connected · USB permission needed");
        content.addView(info);
        new android.app.AlertDialog.Builder(host).setTitle("IR transmitter").setView(content)
            .setPositiveButton("Apply",(dialog,which)->{
                int index=choices.getCheckedRadioButtonId()-100;
                if(index<0||index>=modes.length)return;
                TransmitterSettings.set(host,modes[index],rotate.isChecked());
                refreshTransmitter();
                android.hardware.usb.UsbDevice current=OcrustarUsbLearner.findD552(manager);
                if(usbTransmit&&current!=null&&!manager.hasPermission(current)){
                    OcrustarUsbLearner.requestPermission(host,manager,current);
                    status("USB permission required — grant, then tap a command");
                }else if(usbTransmit&&current==null)status("USB unavailable — insert Ocrustar 045C:0132");
                else status(usbTransmit?"USB selected":"Phone IR selected");
            }).setNegativeButton("Cancel",null).show();
    }

    private void send(int index, boolean haptic) {
        if (closed || index < 0 || index >= items.size()) return;
        IrplusCodec.Item item = items.get(index);
        if (item.space || item.prontoHex.isEmpty()) { status("Not learned"); return; }
        if (busy) {
            if (usbBurstActive && usbTransmit && !texturePreviewActive) {
                final IrplusCodec.Signal queued;
                try { queued=IrplusCodec.decodePronto(item.prontoHex); }
                catch (RuntimeException error) { status("Invalid signal: " + error.getMessage()); return; }
                if (!usbTaps.offer(queued)) { status("IR busy — tap queue full"); return; }
                if (haptic) web.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                return;
            }
            status("IR busy — try again"); return;
        }
        refreshTransmitter();
        final boolean useUsb=usbTransmit;
        final android.hardware.usb.UsbManager manager=useUsb?usbManager():null;
        final android.hardware.usb.UsbDevice dongle=useUsb?OcrustarUsbLearner.findD552(manager):null;
        if(useUsb){
            if(dongle==null){status("USB unavailable — insert Ocrustar 045C:0132");return;}
            if(!manager.hasPermission(dongle)){OcrustarUsbLearner.requestPermission(host,manager,dongle);status("USB permission required — grant, then tap again");return;}
        }else if (emitter == null || !emitter.hasIrEmitter()) { status("Built-in IR unavailable"); return; }
        final IrplusCodec.Signal signal;
        try { signal = IrplusCodec.decodePronto(item.prontoHex); }
        catch (RuntimeException e) { status("Invalid signal: " + e.getMessage()); return; }
        busy = true;
        if (haptic) web.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (useUsb) { startUsbBurst(manager,dongle,signal); return; }
        status((useUsb?"USB sending ":"Sending ") + item.label + "…");
        try {
            worker.execute(() -> {
                String result;
                try {
                    emitter.transmit(signal.carrierHz, signal.microseconds);result = "Sent: " + item.label;
                } catch (RuntimeException error) {
                    result = "IR failed: " + error.getMessage();
                }
                final String message = result;
                host.runOnUiThread(() -> {
                    busy=false;if(closed)return;
                    status(message);
                });
            });
        } catch (RejectedExecutionException ignored) { busy = false; }
    }

    private void cancelUsbTaps() { usbEpoch++; usbTaps.clear(); }

    private void startUsbBurst(android.hardware.usb.UsbManager manager,
            android.hardware.usb.UsbDevice dongle, IrplusCodec.Signal first) {
        usbBurstActive=true;busy=true;
        final int epoch=usbEpoch;
        try {
            worker.execute(() -> {
                final boolean[] uncertain={false};
                String failure=null;
                try {
                    OcrustarUsbLearner.transmitD552Burst(manager,dongle,first,
                            () -> usbTaps.pollFresh(300),
                            message -> {
                                if(message.contains("no ACK observed")) { uncertain[0]=true; usbTaps.clear(); }
                                host.runOnUiThread(() -> { if(!closed&&epoch==usbEpoch)status(message); });
                            },
                            () -> !closed&&!texturePreviewActive&&epoch==usbEpoch);
                } catch(RuntimeException error) { failure=error.getMessage(); if(failure==null)failure="Unknown USB error"; }
                final String problem=failure;
                host.runOnUiThread(() -> {
                    usbBurstActive=false;busy=false;
                    if(closed)return;
                    if(epoch!=usbEpoch||texturePreviewActive){usbTaps.clear();return;}
                    if(problem!=null){
                        usbTaps.clear();status("USB transmission failed");
                        new android.app.AlertDialog.Builder(host).setTitle("Ocrustar transmission diagnostic")
                                .setMessage(problem).setPositiveButton("OK",null).show();
                        return;
                    }
                    if(uncertain[0]){usbTaps.clear();return;}
                    // A tap may arrive just as the worker closes an idle session.
                    // Only send it if still fresh, with the same permitted dongle.
                    IrplusCodec.Signal pending=usbTaps.pollFresh(0);
                    if(pending!=null){
                        android.hardware.usb.UsbDevice current=OcrustarUsbLearner.findD552(manager);
                        if(usbTransmit&&current!=null&&current.getDeviceId()==dongle.getDeviceId()&&manager.hasPermission(current))
                            startUsbBurst(manager,current,pending);
                        else {usbTaps.clear();status("USB unavailable — reconnect Ocrustar");}
                    }
                });
            });
        } catch(RejectedExecutionException ignored) { usbBurstActive=false;busy=false;usbTaps.clear(); }
    }

    public final class Bridge {
        @JavascriptInterface public String installedPacks() { return iconPacks.packs(); }
        @JavascriptInterface public String iconManagerPrefs() { return preferences.getString("icon_manager_v1","{}"); }
        @JavascriptInterface public void saveIconManagerPrefs(String json) {
            if(json==null||json.length()>100000)return;
            try {new JSONObject(json);preferences.edit().putString("icon_manager_v1",json).apply();}catch(Exception ignored){}
        }
        @JavascriptInterface public String packPage(String pkg, String query, int offset) { return iconPacks.page(pkg, query, offset); }
        @JavascriptInterface public String packImage(String reference) { return iconPacks.image(reference); }
        @JavascriptInterface public String data() { return data; }
        @JavascriptInterface public void chooseTransmitter(){host.runOnUiThread(()->GraphicalRemoteDialog.this.chooseTransmitter());}
        @JavascriptInterface public void scanDuplicates(int generation) {
            host.runOnUiThread(() -> {
                if (closed || generation != revision || web == null) return;
                List<IrplusCodec.Item> snapshot = new ArrayList<>(items);
                try {
                    inspectionWorker.execute(() -> {
                        try {
                            IrSignalIndex index = new IrSignalIndex(snapshot);
                            JSONObject result = new JSONObject();
                            result.put("revision",generation);
                            result.put("valid",index.valid); result.put("missing",index.missing); result.put("invalid",index.invalid);
                            JSONArray groups=new JSONArray();
                            for (java.util.Map.Entry<IrSignalIndex.Key,List<Integer>> e:index.groups.entrySet()) {
                                if(e.getValue().size()<2)continue;
                                JSONObject group=new JSONObject();group.put("fingerprint",e.getKey().fingerprint());
                                JSONArray ids=new JSONArray();for(int id:e.getValue())ids.put(id);
                                group.put("ids",ids);groups.put(group);
                            }
                            result.put("groups",groups);
                            host.runOnUiThread(() -> {
                                if (!closed && generation==revision && web!=null)
                                    web.evaluateJavascript("window.studioDuplicates(JSON.parse("+JSONObject.quote(result.toString())+"))",null);
                            });
                        } catch(Exception error) {
                            host.runOnUiThread(() -> {
                                if(!closed&&generation==revision&&web!=null)
                                    web.evaluateJavascript("window.studioDuplicateError()",null);
                            });
                        }
                    });
                }catch(RejectedExecutionException ignored){}
            });
        }
        @JavascriptInterface public void inspectCommand(int id, int generation) {
            host.runOnUiThread(() -> {
                if (closed || generation != revision || id < 0 || id >= items.size() || items.get(id).space || web == null) return;
                List<IrplusCodec.Item> snapshot=new ArrayList<>(items);
                try {
                    inspectionWorker.execute(() -> {
                        try {
                            JSONObject result=new JSONObject();
                            IrplusCodec.Item item=snapshot.get(id);
                            result.put("id",id);result.put("revision",generation);result.put("value",item.prontoHex);
                            JSONArray matches=new JSONArray();result.put("matches",matches);
                            try {
                                IrplusCodec.Signal signal=IrplusCodec.decodePronto(item.prontoHex);
                                IrSignalIndex.Key key=new IrSignalIndex.Key(signal);
                                result.put("carrierHz",signal.carrierHz);result.put("pulses",signal.microseconds.length);
                                result.put("fingerprint",key.fingerprint());
                                IrSignalIndex index=new IrSignalIndex(snapshot);
                                List<Integer> ids=index.groups.get(key);
                                if(ids!=null)for(int other:ids){
                                    if(other==id)continue;
                                    JSONObject match=new JSONObject();match.put("id",other);match.put("label",snapshot.get(other).label);matches.put(match);
                                }
                            }catch(IllegalArgumentException e){result.put("error",item.prontoHex.isEmpty()?"No saved signal to compare.":"Invalid saved signal: "+e.getMessage());}
                            host.runOnUiThread(() -> {
                                if(!closed&&generation==revision&&web!=null)
                                    web.evaluateJavascript("window.studioInspection(JSON.parse("+JSONObject.quote(result.toString())+"))",null);
                            });
                        }catch(Exception ignored){}
                    });
                }catch(RejectedExecutionException ignored){}
            });
        }
        @JavascriptInterface public void press(int id, boolean haptic, int generation) {
            host.runOnUiThread(() -> { if (!closed && generation == revision && !texturePreviewActive) send(id, haptic); });
        }
        @JavascriptInterface public void texturePreviewActive(boolean active, int generation) {
            host.runOnUiThread(() -> { if (!closed && generation == revision) { texturePreviewActive = active; if(active)cancelUsbTaps(); } });
        }
        @JavascriptInterface public void savePreviewPosition(double x, double y, int generation) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1) return;
            host.runOnUiThread(() -> {
                if (closed || generation != revision) return;
                preferences.edit().putFloat("preview_x_v2", (float)x)
                        .putFloat("preview_y_v2", (float)y).apply();
            });
        }
        @JavascriptInterface public void saveStyle(String json, int generation) {
            if (json == null || json.length() > 150000) return;
            host.runOnUiThread(() -> {
                if (closed || generation != revision) return;
                try { new JSONObject(json); preferences.edit().putString(styleKey, json).apply(); }
                catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public void saveAppAppearance(String value) {
            if (value == null || !java.util.Arrays.asList("graphite", "pearl", "black", "silver",
                    "black-aluminum", "gunmetal", "blue-steel", "copper", "titanium",
                    "champagne", "dark-satin", "carbon-fibre", "wood-grain", "leather", "textured-rubber", "premium-aluminum", "gunmetal-titanium", "champagne-brass", "smoked-glass", "slate-stone", "vintage-bakelite", "black-marble", "damascus-steel", "forged-carbon", "rose-gold", "piano-black", "pearlescent", "holographic-metal", "antique-bronze").contains(value)) return;
            preferences.edit().putString("app_appearance_v1", value).apply();
        }
        @JavascriptInterface public void fullscreen(boolean enabled) {
            host.runOnUiThread(() -> {
                if (closed) return;
                preferences.edit().putBoolean("dedicated", enabled).apply();
                if (!enabled) cancelUsbTaps();
                if (dedicated != enabled) applyDedicated(enabled);
                refreshTransmitter();
            });
        }
        @JavascriptInterface public void savePicker(String json) {
            if (json == null || json.length() > 100000) return;
            try { new JSONObject(json); preferences.edit().putString("picker_tiles_v1", json).apply(); }
            catch (Exception ignored) { }
        }
        @JavascriptInterface public void selectRemote(int index, int generation) {
            host.runOnUiThread(() -> {
                if (closed || generation != revision || texturePreviewActive || index < 0 || index >= remoteCount || index == selectedRemote) return;
                if (busy) {
                    if (web != null) web.evaluateJavascript(
                            "window.studioPickerError('IR busy — try again')", null);
                    return;
                }
                try {
                    prepareRemote(index, dedicated);
                } catch (RuntimeException error) {
                    if (web != null) web.evaluateJavascript("window.studioPickerError("
                            + JSONObject.quote("Could not open remote: " + error.getMessage()) + ")", null);
                    return;
                }
                if (web != null) web.evaluateJavascript("window.studioMount(JSON.parse("
                        + JSONObject.quote(data) + "), true)", null);
                remoteSwitch.select(index, dedicated);
            });
        }
        @JavascriptInterface public void close() { host.runOnUiThread(() -> dismiss()); }
    }

    @Override protected void onStop() {
        applyDedicated(false);
        closed = true;
        cancelUsbTaps();
        if(receiverRegistered){try{host.unregisterReceiver(usbEvents);}catch(IllegalArgumentException ignored){}receiverRegistered=false;}
        worker.shutdownNow();
        inspectionWorker.shutdownNow();
        if (web != null) {
            web.removeJavascriptInterface("Studio");
            web.stopLoading();
            if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onStop();
    }
}
