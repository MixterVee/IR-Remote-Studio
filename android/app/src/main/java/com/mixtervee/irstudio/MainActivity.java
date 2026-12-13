package com.mixtervee.irstudio;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/** Learn, organize, replay and export raw Pronto IR commands on Android. */
public class MainActivity extends Activity {
    private static final int IMPORT_DEVICE = 1001;
    private static final int EXPORT_DEVICE = 1002;
    private static final int EXPORT_OCRUSTAR_EXPERIMENT = 1007;
    private static final int BACKUP_LIBRARY = 1003;
    private static final int RESTORE_LIBRARY = 1004;
    private static final int EXPORT_U1_BACKUP = 1005;
    private static final int IMPORT_U1_BACKUP = 1006;
    private static final int EXPORT_STYLED = 1008;
    private static final int IMPORT_STYLED = 1009;
    private static final int BLE_PERMISSION_REQUEST = 2001;
    private static final int DARK = Color.rgb(9, 18, 34);
    private static final int SURFACE = Color.rgb(24, 40, 64);
    private static final int WHITE = Color.rgb(244, 247, 252);
    private static final int MUTED = Color.rgb(183, 201, 225);
    private static final int BLUE = Color.rgb(23, 103, 190);
    private static final int ORANGE = Color.rgb(241, 147, 29);
    private static final int TEAL = Color.rgb(12, 164, 146);
    private static final int PURPLE = Color.rgb(83, 81, 167);

    private final List<IrplusCodec.Remote> remotes = new ArrayList<>();
    private ConsumerIrManager irManager;
    private LinearLayout remoteLayout;
    private TextView status;
    private Spinner deviceSpinner;
    private Button learnButton;
    private Button u1ConnectionButton;
    private Button u1SourceButton;
    private Button harmonySourceButton;
    private Button ocrustarSourceButton;
    private boolean ocrustarLearning;
    private TextView u1Status;
    private TextView receiverHelp;
    private int selectedLearner = LearnerSource.SOFABATON_U1;
    private String lastU1Status = "NOT CONNECTED — Tap Connect U1";
    private SofaBatonU1Ble u1Ble;
    private IrplusCodec.Remote u1TargetRemote;
    private IrplusCodec.Item u1TargetButton;
    private File pendingU1BackupExport;
    private boolean u1LearningConsent;
    private int selectedDevice = 0;
    private boolean launchRemotePending;
    private ScrollView workshopPage;
    private GraphicalRemoteDialog activeRemoteDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        selectedLearner = LearnerSource.normalize(
                getPreferences(MODE_PRIVATE).getInt("selected_learner",
                        LearnerSource.SOFABATON_U1));
        irManager = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);
        u1Ble = new SofaBatonU1Ble(this, new SofaBatonU1Ble.Listener() {
            @Override public void status(String message, boolean connected) {
                if (isFinishing() || isDestroyed()) return;
                lastU1Status = message;
                // U1 state changes must not hijack a selected Harmony learner.
                updateLearnerPanel();
            }

            @Override public void chooseCandidate(
                    List<BluetoothDevice> choices, List<String> names) {
                if (isFinishing() || isDestroyed()) return;
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Choose your SofaBaton U1")
                        .setItems(names.toArray(new String[0]), (d, which) ->
                                u1Ble.connect(choices.get(which), names.get(which)))
                        .setNegativeButton("Cancel", null)
                        .show();
            }

            @Override public void learnReady() {
                if (isFinishing() || isDestroyed()) return;
                if (learnButton != null)
                    learnButton.setText("READY — Press source remote button");
                setStatus("U1 READY. Press and release the original IR remote's button.");
            }

            @Override public void learned(U1Protocol.Signal signal, File previousBackup) {
                if (isFinishing() || isDestroyed()) return;
                restoreLearnButton();
                try {
                    if (u1TargetRemote == null || u1TargetButton == null) {
                        throw new IllegalStateException("No destination button selected");
                    }
                    saveExistingCapture(
                            u1TargetRemote, u1TargetButton, U1Protocol.pronto(signal));
                    // Always mention where the previous IR waveform was backed up.
                    toast("U1 previous slot-8 waveform backed up: "
                            + previousBackup.getName());
                } catch (Exception failure) {
                    toast("U1 capture could not be saved: " + failure.getMessage());
                } finally {
                    u1TargetRemote = null;
                    u1TargetButton = null;
                }
            }

            @Override public void error(String reason) {
                if (isFinishing() || isDestroyed()) return;
                restoreLearnButton();
                setStatus("SofaBaton U1: " + reason);
                toast("U1: " + reason);
            }
        });
        readSavedRemotes();
        launchRemotePending = savedInstanceState == null
                || savedInstanceState.getBoolean("graphical_open", false);
        if (savedInstanceState != null && !launchRemotePending) {
            selectedDevice = savedInstanceState.getInt("workshop_selection", 0);
        } else {
            android.content.SharedPreferences p = getPreferences(MODE_PRIVATE);
            int preferred = RemoteStartup.select(remotes, p.getInt("last_remote_index", -1),
                    p.getString("last_remote_manufacturer", null),
                    p.getString("last_remote_model", null));
            if (preferred >= 0) selectedDevice = preferred;
            else launchRemotePending = false;
        }
        makeUi();
        refreshDevices();
        String availability = irManager != null && irManager.hasIrEmitter()
                ? "Android IR emitter detected. Import a .irplus remote and select a button."
                : "Android's public IR emitter API is unavailable. Import/export still works; transmission requires a supported phone.";
        setStatus(availability);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())){
            // Android owns app selection and USB grants. Never transmit on attach.
            updateLearnerPanel();
            if(activeRemoteDialog!=null)activeRemoteDialog.refreshTransmitter();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        updateLearnerPanel();
        if(activeRemoteDialog!=null)activeRemoteDialog.refreshTransmitter();
        if (launchRemotePending) {
            launchRemotePending = false;
            final int preferred = selectedDevice;
            getWindow().getDecorView().post(() -> {
                if (isFinishing() || isDestroyed() || activeRemoteDialog != null) return;
                if (preferred < 0 || preferred >= remotes.size()) { showWorkshop(); return; }
                selectedDevice = preferred;
                deviceSpinner.setSelection(preferred);
                openGraphicalRemote(true);
            });
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("graphical_open", launchRemotePending ||
                (activeRemoteDialog != null && activeRemoteDialog.isShowing()));
        out.putInt("workshop_selection", selectedDevice);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        if (activeRemoteDialog != null) activeRemoteDialog.dismiss();
        if (u1Ble != null) u1Ble.close();
        super.onDestroy();
    }

    private void showWorkshop() { if (workshopPage != null) workshopPage.setVisibility(View.VISIBLE); }

    private void openGraphicalRemote(boolean forceFullscreen) {
        if (activeRemoteDialog != null) return;
        IrplusCodec.Remote remote = current();
        if (remote == null) { showWorkshop(); toast("Import or create a remote first."); return; }
        if (ocrustarLearning || u1TargetRemote != null) {
            showWorkshop();
            toast("Finish or cancel active learning before opening Remote Mode.");
            return;
        }
        try {
            GraphicalRemoteDialog dialog = new GraphicalRemoteDialog(this, remote, forceFullscreen,
                    new ArrayList<>(remotes), selectedDevice, this::switchGraphicalRemote);
            activeRemoteDialog = dialog;
            dialog.setOnDismissListener(d -> {
                if (activeRemoteDialog == dialog) { activeRemoteDialog = null; showWorkshop(); }
            });
            dialog.show();
            getPreferences(MODE_PRIVATE).edit()
                    .putInt("last_remote_index", selectedDevice)
                    .putString("last_remote_manufacturer", remote.manufacturer)
                    .putString("last_remote_model", remote.model).apply();
        } catch (RuntimeException error) {
            if (activeRemoteDialog != null) activeRemoteDialog.dismiss();
            activeRemoteDialog = null;
            showWorkshop();
            toast("Could not open Remote Mode: " + error.getMessage());
        }
    }

    private void switchGraphicalRemote(int target, boolean fullscreen) {
        if (target < 0 || target >= remotes.size() || target == selectedDevice
                || activeRemoteDialog == null || isFinishing() || isDestroyed()) return;
        selectedDevice = target;
        IrplusCodec.Remote remote = remotes.get(target);
        getPreferences(MODE_PRIVATE).edit()
                .putInt("last_remote_index", target)
                .putString("last_remote_manufacturer", remote.manufacturer)
                .putString("last_remote_model", remote.model).apply();
        deviceSpinner.setSelection(target);
        renderRemote();
    }

    private int dp(float value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    /** Compact, full-page-scrolling home; learning protocols are unchanged. */
    private void makeUi() {
        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.setBackgroundColor(DARK);
        page.setVerticalScrollBarEnabled(true);
        workshopPage = page;
        if (launchRemotePending) page.setVisibility(View.INVISIBLE);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(DARK));
        setContentView(page);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(11), dp(14), dp(28));
        page.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ir_remote_studio);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("IR Remote Studio");
        header.addView(logo, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(11), 0, 0, 0);
        titles.addView(text("IR Remote Studio", 21, WHITE, true));
        titles.addView(text("Android " + BuildConfig.VERSION_NAME +
                "  ·  Learn  ·  Organize", 11, MUTED, false));
        header.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(header);

        // Connection remains prominent; the old side-by-side backup button
        // moved to Tools, preventing clipped labels on smaller phones.
        LinearLayout connection = new LinearLayout(this);
        connection.setOrientation(LinearLayout.VERTICAL);
        connection.setPadding(dp(13), dp(10), dp(13), dp(10));
        connection.setBackground(background(SURFACE, 12));
        LinearLayout.LayoutParams connectionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        connectionParams.setMargins(0, dp(11), 0, dp(9));
        root.addView(connection, connectionParams);
        connection.addView(text("SELECT IR LEARNER", 11, MUTED, true));
        // Three equally visible learning choices, with one connection action.
        LinearLayout sourceRow = new LinearLayout(this);
        sourceRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams sourceParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        sourceParams.setMargins(0, dp(7), 0, dp(7));
        connection.addView(sourceRow, sourceParams);
        u1SourceButton = actionButton("SofaBaton U1", TEAL);
        u1SourceButton.setTextSize(11);
        u1SourceButton.setOnClickListener(v ->
                selectLearner(LearnerSource.SOFABATON_U1));
        sourceRow.addView(u1SourceButton, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        harmonySourceButton = actionButton("Harmony", Color.rgb(44, 61, 88));
        harmonySourceButton.setTextSize(11);
        harmonySourceButton.setOnClickListener(v ->
                selectLearner(LearnerSource.HARMONY_USB));
        LinearLayout.LayoutParams harmonyParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        harmonyParams.setMargins(dp(7), 0, 0, 0);
        sourceRow.addView(harmonySourceButton, harmonyParams);
        ocrustarSourceButton = actionButton("Ocrustar", Color.rgb(44, 61, 88));
        ocrustarSourceButton.setTextSize(11);
        ocrustarSourceButton.setOnClickListener(v ->
                selectLearner(LearnerSource.OCRUSTAR_USB));
        LinearLayout.LayoutParams ocrustarParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        ocrustarParams.setMargins(dp(7), 0, 0, 0);
        sourceRow.addView(ocrustarSourceButton, ocrustarParams);

        LinearLayout connectionRow = new LinearLayout(this);
        connectionRow.setOrientation(LinearLayout.HORIZONTAL);
        connectionRow.setGravity(Gravity.CENTER_VERTICAL);
        u1Status = text("NOT CONNECTED — Tap Connect U1", 12, MUTED, false);
        u1Status.setMaxLines(3);
        connectionRow.addView(u1Status, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        u1ConnectionButton = actionButton("Connect U1", Color.rgb(34, 93, 131));
        u1ConnectionButton.setTextSize(12);
        u1ConnectionButton.setOnClickListener(v -> openSelectedLearner());
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(
                dp(117), dp(41));
        connectParams.setMargins(dp(7), 0, 0, 0);
        connectionRow.addView(u1ConnectionButton, connectParams);
        connection.addView(connectionRow);

        // Always display only the selected learner's short setup guidance.
        // Does not change capture or connection behavior.
        receiverHelp = text("", 11, MUTED, false);
        receiverHelp.setPadding(dp(2), dp(9), dp(2), dp(1));
        connection.addView(receiverHelp);

        learnButton = actionButton("◉  Learn IR Button", TEAL);
        learnButton.setOnClickListener(v -> startLearning());
        LinearLayout.LayoutParams learnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        learnParams.setMargins(0, 0, 0, dp(12));
        root.addView(learnButton, learnParams);

        LinearLayout remotesHeader = new LinearLayout(this);
        remotesHeader.setGravity(Gravity.CENTER_VERTICAL);
        remotesHeader.setOrientation(LinearLayout.HORIZONTAL);
        remotesHeader.addView(text("MY REMOTES", 13, WHITE, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button newRemoteButton = actionButton("+ New Remote", PURPLE);
        newRemoteButton.setTextSize(12);
        newRemoteButton.setOnClickListener(v -> createRemote());
        remotesHeader.addView(newRemoteButton,
                new LinearLayout.LayoutParams(dp(136), dp(42)));
        root.addView(remotesHeader);

        deviceSpinner = new Spinner(this);
        deviceSpinner.setBackground(background(SURFACE, 9));
        deviceSpinner.setPadding(dp(11), dp(6), dp(11), dp(6));
        LinearLayout.LayoutParams pickerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        pickerParams.setMargins(0, dp(6), 0, dp(8));
        root.addView(deviceSpinner, pickerParams);
        deviceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(
                    AdapterView<?> parent, View view, int pos, long id) {
                selectedDevice = pos;
                renderRemote();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        root.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        Button add = actionButton("+ Add Button", PURPLE);
        add.setOnClickListener(v -> createButton());
        actions.addView(add, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        Button tools = actionButton("Tools & Settings", Color.rgb(34, 75, 113));
        tools.setOnClickListener(v -> showToolsMenu());
        LinearLayout.LayoutParams toolsParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        toolsParams.setMargins(dp(8), 0, 0, 0);
        actions.addView(tools, toolsParams);

        Button remoteModeButton = actionButton("Open graphical Remote Mode", TEAL);
        remoteModeButton.setOnClickListener(v -> openGraphicalRemote(false));
        LinearLayout.LayoutParams remoteModeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        remoteModeParams.setMargins(0, dp(8), 0, 0);
        root.addView(remoteModeButton, remoteModeParams);

        // Latest capture/connection status has a compact two-line preview.
        // Tap it for the FULL details; no fixed footer obscures remote buttons.
        status = text("", 12, MUTED, false);
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setBackground(background(SURFACE, 9));
        status.setPadding(dp(10), dp(8), dp(10), dp(8));
        status.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Latest status")
                .setMessage(status.getText().toString())
                .setPositiveButton("Close", null).show());
        status.setContentDescription("Latest status. Tap to view full message.");
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.setMargins(0, dp(9), 0, dp(8));
        root.addView(status, statusParams);

        // All contents scroll together: remote list can never be squeezed
        // into a tiny internal scroll view on short-screen Android devices.
        remoteLayout = new LinearLayout(this);
        remoteLayout.setOrientation(LinearLayout.VERTICAL);
        remoteLayout.setPadding(dp(2), dp(2), dp(2), dp(18));
        root.addView(remoteLayout, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        updateLearnerPanel();
    }

    private void showToolsMenu() {
        // Important: never combine setMessage() with setItems(); Android
        // hides list choices when both are specified in the same dialog.
        final String[] options = {
                "Import .irplus remotes (multiple files)",
                "Export selected remote (.irplus)",
                "Export Ocrustar UIR JSON (experimental)",
                "Layout Editor",
                "Manage selected remote",
                "U1 waveform backups / restore",
                "Full library backup / restore",
                "Harmony USB diagnostics",
                "About / Version",
                "Remote Finder (IR databases)",
                "Import styled IRRS remote",
                "Test Lab (candidate remotes)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Tools & Settings")
                .setItems(options, (d, index) -> {
                    switch (index) {
                        case 0: openImport(); break;
                        case 1:
                            if (current() == null) toast("Create a remote first.");
                            else openExport();
                            break;
                        case 2: openOcrustarExperiment(); break;
                        case 3: showLayoutEditor(); break;
                        case 4:
                            if (current() == null) toast("Select a remote first.");
                            else manageRemote(current());
                            break;
                        case 5: openU1Backups(); break;
                        case 6: showLibraryBackupMenu(); break;
                        case 7: UsbHarmonyInspector.show(this); break;
                        case 8: showAbout(); break;
                        case 9: RemoteDatabase.show(this, this::importDatabaseRemote, this::transmitPreview); break;
                        case 10: openStyledImport(); break;
                        case 11: RemoteDatabase.showLab(this, this::importDatabaseRemote, this::transmitPreview); break;
                        default: break;
                    }
                })
                .setNegativeButton("Close", null).show();
    }

    private Button actionButton(String value) {
        return actionButton(value, BLUE);
    }

    private Button actionButton(String value, int color) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(value);
        b.setTextSize(14);
        b.setTextColor(WHITE);
        b.setBackground(background(color, 12));
        return b;
    }

    private void setStatus(String message) {
        if (status != null) status.setText(message);
    }

    private void refreshDevices() {
        List<String> names = new ArrayList<>();
        for (IrplusCodec.Remote remote : remotes) names.add(remote.displayName());
        if (names.isEmpty()) names.add("No remotes yet — create or learn one");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        deviceSpinner.setAdapter(adapter);
        selectedDevice = Math.min(Math.max(0, selectedDevice), names.size()-1);
        deviceSpinner.setSelection(selectedDevice);
        renderRemote();
    }

    private IrplusCodec.Remote current() {
        if (remotes.isEmpty() || selectedDevice < 0 || selectedDevice >= remotes.size()) return null;
        return remotes.get(selectedDevice);
    }

    private void renderRemote() {
        if (remoteLayout == null) return;
        remoteLayout.removeAllViews();
        IrplusCodec.Remote remote = current();
        if (remote == null) {
            TextView empty = text("No remotes yet.\nTap + New Remote to begin, or use Tools to import a file.",
                    16, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(18), dp(35), dp(18), dp(20));
            remoteLayout.addView(empty);
            return;
        }
        TextView hint = text("Tap a button to send or learn  ·  Hold for options",
                11, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(3), dp(7), dp(3), dp(10));
        remoteLayout.addView(hint);

        LinearLayout row = newRow();
        int used = 0;
        int buttons = 0;
        for (IrplusCodec.Item item : remote.items) {
            if (used + item.span > 12) {
                if (used < 12) addSpace(row, 12-used);
                remoteLayout.addView(row);
                row = newRow();
                used = 0;
            }
            if (item.space) {
                addSpace(row, item.span);
            } else {
                buttons++;
                Button b = new Button(this);
                b.setText(item.label);
                b.setTextColor(WHITE);
                b.setTextSize(item.span <= 3 ? 12 : 14);
                b.setAllCaps(false);
                b.setMaxLines(2);
                b.setPadding(dp(2), dp(4), dp(2), dp(4));
                b.setBackground(background(buttonColor(item.label), 9));
                b.setOnClickListener(v -> {
                    if (item.prontoHex.isEmpty()) startLearning(remote, item);
                    else send(item);
                });
                b.setOnLongClickListener(v -> {
                    editLearnedButton(remote, item);
                    return true;
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(53), item.span);
                p.setMargins(dp(2), dp(3), dp(2), dp(3));
                row.addView(b, p);
            }
            used += item.span;
            if (used == 12) {
                remoteLayout.addView(row);
                row = newRow();
                used = 0;
            }
        }
        if (used > 0) {
            addSpace(row, 12-used);
            remoteLayout.addView(row);
        }
        if (buttons == 0) setStatus("This remote has no playable commands.");
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setWeightSum(12);
        return row;
    }

    private void addSpace(LinearLayout row, int span) {
        View blank = new View(this);
        row.addView(blank, new LinearLayout.LayoutParams(0, dp(53), span));
    }

    private int buttonColor(String label) {
        String name = label.toLowerCase(Locale.ROOT);
        if (name.equals("power") || name.contains("on/off")) return Color.rgb(188, 46, 52);
        if (name.contains("volume") || name.contains("vol")) return Color.rgb(34, 133, 74);
        if (name.contains("channel") || name.equals("ch")) return Color.rgb(151, 112, 12);
        if (name.contains("ok") || name.contains("enter") || name.contains("menu"))
            return ORANGE;
        return Color.rgb(41, 76, 130);
    }

    private void send(IrplusCodec.Item item) {
        if (irManager == null || !irManager.hasIrEmitter()) {
            setStatus("IR unavailable: Android does not expose a compatible built-in emitter.");
            Toast.makeText(this, "This phone's public IR API is unavailable.", Toast.LENGTH_LONG).show();
            return;
        }
        final IrplusCodec.Signal signal;
        try {
            signal = IrplusCodec.decodePronto(item.prontoHex);
        } catch (Exception exception) {
            setStatus("Cannot send " + item.label + ": " + exception.getMessage());
            return;
        }
        setStatus("Transmitting: " + item.label + "...");
        new Thread(() -> {
            try {
                irManager.transmit(signal.carrierHz, signal.microseconds);
                runOnUiThread(() -> setStatus("Transmitted " + item.label
                    + " at " + signal.carrierHz + " Hz. Check the target equipment responded."));
            } catch (Exception exception) {
                runOnUiThread(() -> setStatus("IR transmission failed: " + exception.getMessage()));
            }
        }, "IrStudioTransmit").start();
    }

    private void createRemote() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("e.g. Living Room TV");
        field.setText("");
        field.setPadding(dp(18), dp(14), dp(18), dp(14));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Create a remote")
                .setMessage("Give this remote a name. Learn its buttons whenever you're ready.")
                .setView(field)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", null)
                .create();
        dialog.setOnShowListener(v ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
                    String name = field.getText().toString().trim();
                    if (name.length() < 1 || name.length() > 60) {
                        field.setError("Enter a name up to 60 characters");
                        return;
                    }
                    if (remotes.size() >= 100) {
                        toast("The library supports up to 100 remotes.");
                        return;
                    }
                    IrplusCodec.Remote newRemote = new IrplusCodec.Remote("", name);
                    remotes.add(newRemote);
                    try {
                        saveRemotes();
                        selectedDevice = remotes.size() - 1;
                        refreshDevices();
                        setStatus("Created " + name + ". Add a button or learn a command.");
                        dialog.dismiss();
                    } catch (Exception error) {
                        remotes.remove(newRemote);
                        toast("Could not save remote: " + error.getMessage());
                    }
                }));
        dialog.show();
    }

    private void createButton() {
        createButton(false);
    }

    private void createButton(boolean learnAfterCreation) {
        IrplusCodec.Remote remote = current();
        if (remote == null) {
            new AlertDialog.Builder(this).setTitle("Create a remote first")
                    .setMessage("Choose New Remote before adding buttons.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        EditText nameField = new EditText(this);
        nameField.setSingleLine(true);
        nameField.setHint("Power, Input, Volume Up...");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Add button to " + remote.displayName())
                .setMessage("Create a named button now; learn its IR code later.")
                .setView(nameField).setNegativeButton("Cancel", null)
                .setPositiveButton("Add button", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(
                AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
            String label = nameField.getText().toString().trim();
            if (label.isEmpty() || label.length() > 40) {
                nameField.setError("Enter 1-40 characters"); return;
            }
            if (remote.items.size() >= 500) {
                toast("This remote already has 500 buttons."); return;
            }
            for (IrplusCodec.Item item : remote.items) {
                if (!item.space && item.label.equalsIgnoreCase(label)) {
                    nameField.setError("Button name already exists."); return;
                }
            }
            IrplusCodec.Item item = new IrplusCodec.Item(label, "", 6, false);
            remote.items.add(item);
            try {
                saveRemotes();
                renderRemote();
                setStatus("Added '" + label + "'. Tap it to learn a signal.");
                dialog.dismiss();
                if (learnAfterCreation) startLearning(remote, item);
            } catch (Exception error) {
                remote.items.remove(item);
                toast("Could not save button: " + error.getMessage());
            }
        }));
        dialog.show();
    }

    private File u1BackupFolder() {
        return new File(getFilesDir(), "U1-Learn-Backups");
    }

    private void selectLearner(int learner) {
        if ((u1Ble != null && u1Ble.isLearning()) || ocrustarLearning
                || (learnButton != null && !learnButton.isEnabled())) {
            toast("Finish the current IR capture before changing learners.");
            return;
        }
        selectedLearner = LearnerSource.normalize(learner);
        getPreferences(MODE_PRIVATE).edit()
                .putInt("selected_learner", selectedLearner).apply();
        updateLearnerPanel();
        setStatus(selectedLearner == LearnerSource.SOFABATON_U1
                ? "SofaBaton U1 selected — Bluetooth learning."
                : (selectedLearner == LearnerSource.OCRUSTAR_USB
                        ? "Ocrustar USB selected — direct IR learning."
                        : "Harmony 300/350 selected — USB learning."));
    }

    private void openSelectedLearner() {
        if (selectedLearner == LearnerSource.OCRUSTAR_USB) {
            showOcrustarSetup();
            return;
        }
        if (selectedLearner == LearnerSource.HARMONY_USB) {
            UsbHarmonyInspector.show(this);
            // USB permission may be granted from the Android system dialog.
            if (u1ConnectionButton != null) {
                u1ConnectionButton.postDelayed(this::updateLearnerPanel, 1200);
            }
        } else {
            openU1Connection();
        }
    }

    /** Read-only device detection plus explicit Android USB permission. */
    private void showOcrustarSetup() {
        UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
        String report = OcrustarUsbLearner.describeUsb(usb);
        UsbDevice dongle = OcrustarUsbLearner.find(usb);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("Ocrustar USB • Setup")
                .setMessage(report + "\n\nClose the official Ocrustar app before "
                        + "learning, since only one app can use the dongle at a time.")
                .setNegativeButton("Close", null);
        if (usb != null && dongle != null && !usb.hasPermission(dongle)) {
            dialog.setPositiveButton("Grant USB access", (d, w) -> {
                try {
                    OcrustarUsbLearner.requestPermission(this, usb, dongle);
                } catch (RuntimeException error) {
                    toast("Cannot request Ocrustar USB access: " + error.getMessage());
                }
            });
        } else {
            dialog.setPositiveButton("Refresh", (d, w) -> {
                updateLearnerPanel();
                showOcrustarSetup();
            });
        }
        dialog.show();
    }

    private String harmonyUsbStatus() {
        UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
        if (usb == null) return "HARMONY USB — Android USB service unavailable";
        try {
            for (UsbDevice device : usb.getDeviceList().values()) {
                if (HarmonyUsbIds.isHarmony300Or350(device.getVendorId(),
                        device.getProductId())) {
                    return usb.hasPermission(device)
                            ? "USB ACCESS GRANTED — Ready to learn"
                            : "HARMONY DETECTED — Tap USB Setup for permission";
                }
            }
        } catch (RuntimeException failure) {
            return "HARMONY USB — Reconnect your USB cable";
        }
        return "NOT CONNECTED — Plug in Harmony 300/350";
    }

    private void updateLearnerPanel() {
        boolean u1Selected = selectedLearner == LearnerSource.SOFABATON_U1;
        boolean connected = u1Ble != null && u1Ble.isConnected();
        if (u1SourceButton != null) {
            u1SourceButton.setSelected(u1Selected);
            u1SourceButton.setBackground(background(
                    u1Selected ? TEAL : Color.rgb(44, 61, 88), 9));
        }
        boolean harmonySelected = selectedLearner == LearnerSource.HARMONY_USB;
        boolean ocrustarSelected = selectedLearner == LearnerSource.OCRUSTAR_USB;
        if (harmonySourceButton != null) {
            harmonySourceButton.setSelected(harmonySelected);
            harmonySourceButton.setBackground(background(
                    harmonySelected ? TEAL : Color.rgb(44, 61, 88), 9));
        }
        if (ocrustarSourceButton != null) {
            ocrustarSourceButton.setSelected(ocrustarSelected);
            ocrustarSourceButton.setBackground(background(
                    ocrustarSelected ? TEAL : Color.rgb(44, 61, 88), 9));
        }
        if (u1ConnectionButton != null) {
            u1ConnectionButton.setText(LearnerSource.connectionLabel(
                    selectedLearner, connected));
        }
        String selectedStatus;
        if (u1Selected) selectedStatus = lastU1Status;
        else if (harmonySelected) selectedStatus = harmonyUsbStatus();
        else selectedStatus = OcrustarUsbLearner.status(
                (UsbManager) getSystemService(USB_SERVICE));
        boolean ready = u1Selected ? connected
                : (harmonySelected
                        ? selectedStatus.startsWith("USB ACCESS GRANTED")
                        : selectedStatus.contains("USB ACCESS GRANTED"));
        if (u1Status != null) {
            u1Status.setText(selectedStatus);
            u1Status.setTextColor(ready ? TEAL : MUTED);
        }
        if (receiverHelp != null) {
            receiverHelp.setText(LearnerSource.connectionHint(
                    selectedLearner, ready));
        }
        if (learnButton != null && learnButton.isEnabled()
                && (u1Ble == null || !u1Ble.isLearning())) {
            learnButton.setText(LearnerSource.learnLabel(selectedLearner));
        }
    }

    private void restoreLearnButton() {
        if (learnButton == null) return;
        learnButton.setEnabled(true);
        updateLearnerPanel();
    }

    private boolean hasU1Permissions() {
        String[] permissions = Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN,
                               Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        List<String> missing = new ArrayList<>();
        for (String permission : permissions) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED)
                missing.add(permission);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), BLE_PERMISSION_REQUEST);
            return false;
        }
        return true;
    }

    @Override public void onRequestPermissionsResult(int requestCode,
                                                     String[] permissions,
                                                     int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != BLE_PERMISSION_REQUEST) return;
        boolean granted = results.length > 0;
        for (int result : results) {
            if (result != PackageManager.PERMISSION_GRANTED) granted = false;
        }
        if (granted) openU1Connection();
        else setStatus("Bluetooth scan/connect permission is needed for SofaBaton U1.");
    }

    private void openU1Connection() {
        if (!hasU1Permissions()) return;
        if (u1Ble.isLearning()) {
            toast("Finish the current U1 learning operation first.");
            return;
        }
        if (u1Ble.isConnected()) {
            new AlertDialog.Builder(this).setTitle("SofaBaton U1 connected")
                    .setMessage(u1Ble.deviceName()
                            + "\n\nYou can learn existing or new buttons directly on the main screen. "
                            + "Saved U1 waveforms are managed in U1 Backups / Restore.")
                    .setPositiveButton("Keep connected", null)
                    .setNegativeButton("Disconnect", (d, w) -> {
                        u1Ble.disconnect();
                        lastU1Status = "NOT CONNECTED — Scan again";
                        restoreLearnButton();
                    }).show();
        } else {
            u1Ble.scan();
        }
    }

    private void learnWithU1(IrplusCodec.Remote remote, IrplusCodec.Item button) {
        if (button.space || !remote.items.contains(button)) {
            toast("Choose an existing named button to learn.");
            return;
        }
        if (!u1LearningConsent) {
            new AlertDialog.Builder(this)
                    .setTitle("SofaBaton U1 learning")
                    .setMessage("Before EVERY capture, IR Remote Studio will read "
                            + "and back up the U1's existing slot-8 IR waveform. "
                            + "Learning can overwrite slot 8. The backup can be "
                            + "restored into the Android library or exported, "
                            + "but it CANNOT reprogram or fully restore the U1.\n\n"
                            + "Proceed using the verified Windows v0.3.3 learning commands?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Start learning", (d, w) -> {
                        u1LearningConsent = true;
                        beginU1Capture(remote, button);
                    }).show();
        } else {
            beginU1Capture(remote, button);
        }
    }

    private void beginU1Capture(IrplusCodec.Remote remote, IrplusCodec.Item button) {
        if (u1Ble == null || !u1Ble.isConnected()) {
            toast("Connect SofaBaton U1 Bluetooth first.");
            return;
        }
        if (u1Ble.isLearning()) {
            toast("SofaBaton U1 is already learning.");
            return;
        }
        u1TargetRemote = remote;
        u1TargetButton = button;
        learnButton.setEnabled(false);
        learnButton.setText("BACKING UP U1 IR...");
        setStatus("Reading, writing and verifying the existing slot-8 backup "
                + "before the U1 is armed.");
        u1Ble.learn(u1BackupFolder());
    }

    private void openU1Backups() {
        File[] backups = U1BackupStore.list(u1BackupFolder());
        List<String> options = new ArrayList<>();
        options.add("Import a Windows/Android U1 waveform JSON...");
        if (backups.length == 0) {
            options.add("No local U1 backups yet — learn a command first");
        } else {
            for (File backup : backups) options.add(backup.getName());
        }
        // Android AlertDialog gives setMessage() priority over setItems():
        // using both hides the choices entirely. Keep this a LIST dialog.
        new AlertDialog.Builder(this)
                .setTitle("U1 backups (restore to APP, not remote)")
                .setItems(options.toArray(new String[0]), (d, selected) -> {
                    if (selected == 0) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        intent.setType("*/*");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(intent, IMPORT_U1_BACKUP);
                    } else if (backups.length == 0) {
                        new AlertDialog.Builder(this)
                                .setTitle("No U1 backups found")
                                .setMessage("A slot-8 waveform backup is saved before "
                                        + "each successful U1 learning attempt. "
                                        + "You can also import a previous Windows "
                                        + "or Android U1 waveform JSON backup.")
                                .setPositiveButton("OK", null).show();
                    } else {
                        showU1BackupActions(backups[selected - 1]);
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showU1BackupActions(File backup) {
        new AlertDialog.Builder(this)
                .setTitle(backup.getName())
                .setItems(new String[]{
                        "Restore IR waveform into Android library button",
                        "Export this backup JSON"
                }, (d, which) -> {
                    if (which == 0) restoreU1WaveformToLibrary(backup);
                    else {
                        pendingU1BackupExport = backup;
                        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        intent.setType("application/json");
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.putExtra(Intent.EXTRA_TITLE, backup.getName());
                        startActivityForResult(intent, EXPORT_U1_BACKUP);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void restoreU1WaveformToLibrary(File backup) {
        IrplusCodec.Remote remote = current();
        if (remote == null) {
            new AlertDialog.Builder(this)
                    .setTitle("Create a remote")
                    .setMessage("Create/select an Android remote before restoring "
                            + "a saved U1 IR waveform to one of its buttons.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        List<IrplusCodec.Item> buttons = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (IrplusCodec.Item item : remote.items) {
            if (!item.space) {
                buttons.add(item);
                labels.add(item.label);
            }
        }
        if (buttons.isEmpty()) {
            toast("Add a named button before restoring a waveform.");
            return;
        }
        final String pronto;
        try {
            pronto = U1Protocol.pronto(U1BackupStore.read(backup));
        } catch (Exception issue) {
            toast("Backup cannot be converted to IRplus: " + issue.getMessage());
            return;
        }
        // Keep the destination list visible: setMessage() would hide it.
        // This operation changes only Android's app library; no U1 writes.
        new AlertDialog.Builder(this)
                .setTitle("Restore into Android library (NOT U1)")
                .setItems(labels.toArray(new String[0]), (d, index) -> {
                    IrplusCodec.Item item = buttons.get(index);
                    try {
                        IrplusCodec.Item updated = item.addCapture(pronto);
                        if (replaceButtonAndSave(remote, item, updated)) {
                            setStatus("Restored U1 backup into Android button '"
                                    + updated.label + "'. U1 hardware unchanged.");
                        }
                    } catch (Exception e) {
                        toast("Restore failed: " + e.getMessage());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAbout() {
        String capabilities = "Android " + BuildConfig.VERSION_NAME
                + "\n\nLearn: compatible Logitech Harmony 300/350 over USB. "
                + "SofaBaton U1 Bluetooth scan, identity verification and "
                + "backup-before-learning are included as an Android test feature. "
                + "U1 Bluetooth capture and IRplus export were successfully tested on a physical remote. "
                + "A waveform backup can restore to the Android library, "
                + "not the U1's internal programming."
                + "\n\nLibrary: named remotes, raw IR captures, comparison, "
                + "layout order and width, full JSON library backup and .irplus import/export."
                + "\n\nLocal data: " + getFilesDir().getAbsolutePath()
                + "\n\nProject: github.com/MixterVee/IR-Remote-Studio"
                + "\nLicense: MIT";
        new AlertDialog.Builder(this).setTitle("About IR Remote Studio")
                .setMessage(capabilities)
                .setNegativeButton("Close", null)
                .setNeutralButton("Library backup...", (d, w) -> showLibraryBackupMenu())
                .setPositiveButton("Project on GitHub", (d, w) -> {
                    Intent open = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/MixterVee/IR-Remote-Studio"));
                    startActivity(open);
                }).show();
    }

    private void showLayoutEditor() {
        IrplusCodec.Remote remote = current();
        if (remote == null) {
            toast("Create or select a remote first."); return;
        }
        RemoteLayoutDraft draft = new RemoteLayoutDraft(remote);
        if (draft.size() == 0) {
            toast("Add a button before arranging the layout."); return;
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(17), dp(6), dp(17), dp(8));
        body.addView(text("Button order and width are changed here, not on "
                + "the main learning screen. Cancel discards all edits.",
                12, MUTED, false));
        Spinner picker = new Spinner(this);
        body.addView(picker, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(53)));
        Spinner widths = new Spinner(this);
        String[] options = new String[12];
        for (int i = 0; i < 12; i++) options[i] = (i + 1) + " columns";
        ArrayAdapter<String> widthAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, options);
        widthAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        widths.setAdapter(widthAdapter);
        body.addView(widths, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(49)));
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        Button up = actionButton("Move Up");
        Button down = actionButton("Move Down");
        Button apply = actionButton("Apply width", TEAL);
        controls.addView(up, new LinearLayout.LayoutParams(0, dp(50), 1));
        controls.addView(down, new LinearLayout.LayoutParams(0, dp(50), 1));
        controls.addView(apply, new LinearLayout.LayoutParams(0, dp(50), 1));
        body.addView(controls);
        TextView previewTitle = text("12-COLUMN PREVIEW", 12, MUTED, true);
        previewTitle.setPadding(0, dp(18), 0, dp(7));
        body.addView(previewTitle);
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setPadding(dp(8), dp(8), dp(8), dp(8));
        preview.setBackground(background(SURFACE, 8));
        body.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final int[] index = {0};
        final Runnable redraw = () -> {
            List<String> names = new ArrayList<>();
            for (IrplusCodec.Item item : draft.items()) {
                names.add((item.space ? "(Space)" : item.label)
                        + "  •  " + item.span + "/12");
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, names);
            adapter.setDropDownViewResource(
                    android.R.layout.simple_spinner_dropdown_item);
            picker.setAdapter(adapter);
            if (!names.isEmpty()) {
                index[0] = Math.min(index[0], names.size() - 1);
                picker.setSelection(index[0]);
                widths.setSelection(draft.get(index[0]).span - 1);
            }
            renderLayoutPreview(preview, draft.items());
        };
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(
                    AdapterView<?> parent, View view, int position, long id) {
                index[0] = position;
                widths.setSelection(draft.get(position).span - 1);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        up.setOnClickListener(v -> {
            index[0] = draft.move(index[0], -1);
            redraw.run();
        });
        down.setOnClickListener(v -> {
            index[0] = draft.move(index[0], 1);
            redraw.run();
        });
        apply.setOnClickListener(v -> {
            draft.setWidth(index[0], widths.getSelectedItemPosition() + 1);
            redraw.run();
        });
        redraw.run();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Layout Editor • " + remote.displayName())
                .setView(scroll).setNegativeButton("Cancel", null)
                .setPositiveButton("Save layout", null).create();
        dialog.setOnShowListener(v ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(w -> {
                    List<IrplusCodec.Item> original = new ArrayList<>(remote.items);
                    draft.applyTo(remote);
                    try {
                        saveRemotes();
                        renderRemote();
                        setStatus("Saved button order and widths.");
                        dialog.dismiss();
                    } catch (Exception error) {
                        remote.items.clear();
                        remote.items.addAll(original);
                        toast("Layout save failed: " + error.getMessage());
                    }
                }));
        dialog.show();
    }

    /** Noninteractive twelve-column preview matches the exported button layout. */
    private void renderLayoutPreview(LinearLayout container,
                                     List<IrplusCodec.Item> items) {
        container.removeAllViews();
        LinearLayout row = newRow();
        int used = 0;
        for (IrplusCodec.Item item : items) {
            if (used + item.span > 12 && used > 0) {
                addSpace(row, 12 - used);
                container.addView(row);
                row = newRow();
                used = 0;
            }
            if (item.space) {
                addSpace(row, item.span);
            } else {
                String label = item.label;
                if (item.prontoHex.isEmpty()) label += " (empty)";
                TextView sample = text(label, item.span <= 3 ? 10 : 12, WHITE, true);
                sample.setGravity(Gravity.CENTER);
                sample.setMaxLines(2);
                sample.setPadding(dp(2), dp(2), dp(2), dp(2));
                sample.setBackground(background(
                        item.prontoHex.isEmpty()
                                ? Color.rgb(80, 90, 105)
                                : buttonColor(item.label), 7));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, dp(47), item.span);
                params.setMargins(dp(2), dp(3), dp(2), dp(3));
                row.addView(sample, params);
            }
            used += item.span;
            if (used == 12) {
                container.addView(row);
                row = newRow();
                used = 0;
            }
        }
        if (used > 0) {
            addSpace(row, 12 - used);
            container.addView(row);
        }
    }

    /**
     * Ocrustar USB: reuse the existing named remote/button library and auto
     * save workflow. No changes to U1 and Harmony learning protocols.
     */
    private void learnWithOcrustar(IrplusCodec.Remote remote,
                                   IrplusCodec.Item button) {
        if (remote == null || button == null) {
            IrplusCodec.Remote chosen = current();
            if (chosen == null) {
                new AlertDialog.Builder(this).setTitle("Create a remote first")
                        .setMessage("Create a remote and a named button, then "
                                + "capture the command with Ocrustar USB.")
                        .setPositiveButton("OK", null).show();
                return;
            }
            boolean hasButtons = false;
            for (IrplusCodec.Item item : chosen.items)
                if (!item.space) { hasButtons = true; break; }
            if (hasButtons) chooseExistingForLearning(chosen);
            else createButton(true);
            return;
        }
        UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
        UsbDevice dongle = OcrustarUsbLearner.find(usb);
        if (dongle == null || usb == null || !usb.hasPermission(dongle)) {
            new AlertDialog.Builder(this)
                    .setTitle("Connect Ocrustar USB")
                    .setMessage("Insert the Ocrustar USB-C dongle, then tap "
                            + "USB Setup and grant access. Close the official "
                            + "Ocrustar app before learning.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("USB Setup", (d, w) -> showOcrustarSetup())
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Learn with Ocrustar USB")
                .setMessage("Use an IR-emitting source remote: Bluetooth-paired "
                        + "TCL and other smart remotes may not send IR at all. "
                        + "Check the source using your phone camera and a known "
                        + "IR remote such as Logitech Harmony.\n\n"
                        + "After LISTENING appears, press and release one button. "
                        + "Learning lasts up to 15 seconds. The receiver is stopped "
                        + "even on failure. Capture assumes a 38 kHz carrier. "
                        + "No firmware or configuration commands will be sent.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Start learning", (d, w) ->
                        beginOcrustarCapture(usb, dongle, remote, button))
                .show();
    }

    private void beginOcrustarCapture(UsbManager usb, UsbDevice dongle,
                                     IrplusCodec.Remote remote,
                                     IrplusCodec.Item button) {
        if (ocrustarLearning || (u1Ble != null && u1Ble.isLearning())) {
            toast("An infrared capture is already in progress.");
            return;
        }
        ocrustarLearning = true;
        learnButton.setEnabled(false);
        learnButton.setText("Connecting to Ocrustar...");
        setStatus("Verifying Ocrustar USB identity and opening its IR receiver.");
        new Thread(() -> {
            String pronto = null, problem = null, captureReport = null;
            try {
                if (dongle.getVendorId() == OcrustarIrCapture.VID
                        && dongle.getProductId() == OcrustarIrCapture.PID) {
                    // Hardware-tested v0.4 path: FC/FA/FE/FD only; no IR replay.
                    OcrustarIrCapture.Result captured = OcrustarIrCapture.capture(
                            usb, dongle, () -> runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                learnButton.setText("LISTENING — Press IR button NOW");
                                setStatus("Ocrustar D552 is listening. Use a source remote "
                                        + "confirmed to emit infrared (not Bluetooth). "
                                        + "Press and release one button now.");
                            }));
                    captureReport = captured.report;
                    pronto = captured.pronto;
                    if (!captured.successful()) problem = captureReport;
                } else {
                    // Preserve the legacy backend for other Ocrustar variants.
                    pronto = OcrustarUsbLearner.learn(usb, dongle,
                            new OcrustarUsbLearner.Progress() {
                        @Override public void ready(String model) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                learnButton.setText("LISTENING — Press IR button");
                                setStatus("Ocrustar " + model
                                        + ": listening for an infrared command.");
                            });
                        }
                        @Override public void acknowledged(String model) {
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                learnButton.setText("READY — Press source IR button");
                            });
                        }
                    });
                }
            } catch (Exception error) {
                problem = error.getMessage();
                if (problem == null) problem = error.getClass().getSimpleName();
            }
            final String result = pronto, failure = problem, details = captureReport;
            runOnUiThread(() -> {
                ocrustarLearning = false;
                if (isFinishing() || isDestroyed()) return;
                restoreLearnButton();
                updateLearnerPanel();
                if (result != null) {
                    if (remote != null && button != null)
                        saveExistingCapture(remote, button, result);
                    else showCapturePreview(result,
                            details == null
                                    ? "Ocrustar USB IR learned; assumed 38 kHz carrier."
                                    : details);
                } else {
                    setStatus("Ocrustar learning failed: " + failure);
                    new AlertDialog.Builder(this)
                            .setTitle("Ocrustar USB learning diagnostics")
                            .setMessage(failure + "\n\nNo IR command was saved. "
                                    + "Use Copy report to share the USB receive "
                                    + "details. USB Setup can also list interfaces.")
                            .setNeutralButton("Copy report", (dialog, which) -> {
                                android.content.ClipboardManager clipboard =
                                        (android.content.ClipboardManager)
                                        getSystemService(CLIPBOARD_SERVICE);
                                if (clipboard != null) {
                                    clipboard.setPrimaryClip(
                                            android.content.ClipData.newPlainText(
                                                    "IR Remote Studio Ocrustar report",
                                                    "Ocrustar 045C:0132, v"
                                                    + BuildConfig.VERSION_NAME
                                                    + "\n" + failure));
                                    toast("Ocrustar diagnostics copied.");
                                }
                            })
                            .setPositiveButton("Close", null).show();
                }
            });
        }, "OcrustarUsbLearning").start();
    }

    /** The receiver dropdown, not attached hardware, determines capture. */
    private void startLearning() {
        startLearning(null, null);
    }

    private void startLearning(IrplusCodec.Remote targetRemote,
                               IrplusCodec.Item targetButton) {
        LearnerSource.Route route = LearnerSource.captureRoute(
                selectedLearner, u1Ble != null && u1Ble.isConnected());
        if (route == LearnerSource.Route.CONNECT_U1_FIRST) {
            new AlertDialog.Builder(this)
                    .setTitle("Connect SofaBaton U1")
                    .setMessage("SofaBaton U1 Bluetooth is selected but not "
                            + "connected. Connect the U1 or choose Harmony USB "
                            + "above before learning.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Connect U1",
                            (d, w) -> openU1Connection()).show();
            return;
        }
        if (route == LearnerSource.Route.OCRUSTAR_USB) {
            learnWithOcrustar(targetRemote, targetButton);
            return;
        }
        if (route == LearnerSource.Route.U1_BLUETOOTH) {
            if (targetRemote == null || targetButton == null) {
                IrplusCodec.Remote currentRemote = current();
                if (currentRemote == null) {
                    new AlertDialog.Builder(this)
                            .setTitle("Create a remote")
                            .setMessage("Create a remote and a named button before U1 learning.")
                            .setPositiveButton("OK", null).show();
                    return;
                }
                boolean hasButtons = false;
                for (IrplusCodec.Item item : currentRemote.items) {
                    if (!item.space) hasButtons = true;
                }
                if (hasButtons) chooseExistingForLearning(currentRemote);
                else createButton(true);
                return;
            }
            learnWithU1(targetRemote, targetButton);
            return;
        }
        UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
        UsbDevice harmony = null;
        if (usb != null) {
            for (UsbDevice device : usb.getDeviceList().values()) {
                if (HarmonyUsbIds.isHarmony300Or350(device.getVendorId(),
                        device.getProductId())) {
                    harmony = device;
                    break;
                }
            }
        }
        if (harmony == null || !usb.hasPermission(harmony)) {
            new AlertDialog.Builder(this)
                    .setTitle("Connect your Harmony 300")
                    .setMessage("Connect the Harmony to your phone with USB and grant "
                            + "permission using USB Setup above. "
                            + "Your existing Harmony buttons won't be changed.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Connect / grant permission",
                            (d, w) -> UsbHarmonyInspector.show(this))
                    .show();
            return;
        }
        final UsbDevice target = harmony;
        final UsbManager manager = usb;
        new AlertDialog.Builder(this)
                .setTitle("Learn an IR button")
                .setMessage("Aim another IR remote at the Harmony 300. Tap Start, "
                        + "wait until IR Remote Studio says READY, then press and "
                        + "release ONE button. A compatible capture can be tested "
                        + "and named before it's saved to your phone.\n\n"
                        + "The Harmony's own programming and firmware are untouched.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Start learning", (d, w) -> {
                    learnButton.setEnabled(false);
                    learnButton.setText("Connecting to Harmony...");
                    AtomicReference<String> candidate = new AtomicReference<>();
                    new Thread(() -> {
                        String report = HarmonyMhProbe.runCapture(manager, target,
                                () -> runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    learnButton.setText("READY • Press source button");
                                    toast("READY! Press and release the source remote button.");
                                }),
                                candidate::set);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            learnButton.setEnabled(true);
                            updateLearnerPanel();
                            String pronto = candidate.get();
                            if (pronto == null) {
                                showFailedLearning(report);
                            } else if (targetRemote != null && targetButton != null) {
                                saveExistingCapture(targetRemote, targetButton, pronto);
                            } else {
                                showCapturePreview(pronto, report);
                            }
                        });
                    }, "HarmonyLearnAndPreview").start();
                }).show();
    }

    private boolean replaceButtonAndSave(IrplusCodec.Remote remote,
                                          IrplusCodec.Item oldItem,
                                          IrplusCodec.Item replacement) {
        int index = remote.items.indexOf(oldItem);
        if (index < 0) {
            toast("The button was removed. No capture was saved.");
            return false;
        }
        remote.items.set(index, replacement);
        try {
            saveRemotes();
            renderRemote();
            return true;
        } catch (Exception error) {
            remote.items.set(index, oldItem);
            toast("Could not save IR library: " + error.getMessage());
            return false;
        }
    }

    private void saveExistingCapture(IrplusCodec.Remote remote,
                                     IrplusCodec.Item item, String pronto) {
        // Validates and saves to the preselected button as soon as capture ends.
        // A failure rolls back and never reports success.
        try {
            IrplusCodec.Item changed = item.addCapture(pronto);
            if (!replaceButtonAndSave(remote, item, changed)) return;
            setStatus("Auto-saved '" + changed.label + "' ("
                    + changed.captures.size() + " samples). "
                    + changed.sampleStatus() + ". Ready for IRplus export.");
            showLearningChoices(remote);
        } catch (IllegalArgumentException error) {
            toast("Invalid IR capture: " + error.getMessage());
        }
    }

    private void showLearningChoices(IrplusCodec.Remote remote) {
        new AlertDialog.Builder(this)
                .setTitle("IR command saved")
                .setMessage("The IR command was saved to this remote. "
                        + "What would you like to learn next?")
                .setPositiveButton("New button",
                        (d, w) -> createButton(true))
                .setNeutralButton("Existing button",
                        (d, w) -> chooseExistingForLearning(remote))
                .setNegativeButton("Finish",
                        (d, w) -> setStatus(
                                "Learning finished. Saved commands are ready for IRplus."))
                .show();
    }

    private void chooseExistingForLearning(IrplusCodec.Remote remote) {
        List<IrplusCodec.Item> eligible = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (IrplusCodec.Item item : remote.items) {
            if (!item.space) {
                eligible.add(item);
                labels.add(item.label + "  •  " + item.sampleStatus());
            }
        }
        if (eligible.isEmpty()) {
            createButton(true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Learn an existing button")
                .setItems(labels.toArray(new String[0]), (d, which) ->
                        startLearning(remote, eligible.get(which)))
                .setNegativeButton("Cancel", null).show();
    }

    private void showFailedLearning(String report) {
        new AlertDialog.Builder(this)
                .setTitle("No verified IR command yet")
                .setMessage("A command can be saved only when the capture, STOP and "
                        + "CLOSE checks succeed. See the diagnostic below:\n\n" + report)
                .setNegativeButton("Close", null)
                .setNeutralButton("Copy diagnostic",
                        (d, w) -> copyText("Harmony learning diagnostic", report))
                .show();
    }

    private void showCapturePreview(String pronto, String report) {
        final IrplusCodec.Signal signal;
        try {
            signal = IrplusCodec.decodePronto(pronto);
        } catch (IllegalArgumentException bad) {
            showFailedLearning(report + "\nPronto validation error: " + bad.getMessage());
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(9), dp(20), dp(4));

        TextView success = text("SIGNAL RECEIVED", 13, TEAL, true);
        content.addView(success);
        TextView details = text(signal.carrierHz + " Hz   •   "
                + (signal.microseconds.length / 2)
                + " timing pairs\nTest it against the target equipment before saving.",
                13, MUTED, false);
        details.setPadding(0, dp(4), 0, dp(12));
        content.addView(details);

        TextView labelText = text("BUTTON NAME", 11, MUTED, true);
        content.addView(labelText);
        EditText buttonName = new EditText(this);
        buttonName.setSingleLine(true);
        buttonName.setHint("Power, Volume Up, Input...");
        buttonName.setText("");
        content.addView(buttonName);

        TextView targetText = text("SAVE TO REMOTE", 11, MUTED, true);
        targetText.setPadding(0, dp(14), 0, dp(4));
        content.addView(targetText);
        List<String> targets = new ArrayList<>();
        targets.add("+ Create a new remote");
        for (IrplusCodec.Remote remote : remotes) targets.add(remote.displayName());
        Spinner targetSpinner = new Spinner(this);
        ArrayAdapter<String> pickerAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, targets);
        pickerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        targetSpinner.setAdapter(pickerAdapter);
        content.addView(targetSpinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(49)));

        EditText remoteName = new EditText(this);
        remoteName.setSingleLine(true);
        remoteName.setHint("New remote name, e.g. Bedroom TV");
        content.addView(remoteName);
        int defaultTarget = remotes.isEmpty() ? 0 : Math.min(selectedDevice + 1,
                remotes.size());
        targetSpinner.setSelection(defaultTarget);
        remoteName.setVisibility(defaultTarget == 0 ? View.VISIBLE : View.GONE);
        targetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view,
                                                  int position, long id) {
                remoteName.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        Button test = actionButton("▶  Test IR on target device", TEAL);
        test.setOnClickListener(v -> transmitPreview(pronto));
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(49));
        testParams.setMargins(0, dp(13), 0, dp(5));
        content.addView(test, testParams);

        Button copy = actionButton("Copy Pronto Hex", Color.rgb(39, 72, 113));
        copy.setOnClickListener(v -> copyText("Captured Pronto Hex", pronto));
        content.addView(copy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));

        TextView note = text("Name this NEW button and save it to your "
                + "library. Existing buttons auto-save immediately after capture. "
                + "No USB learner programming is changed.", 11, MUTED, false);
        note.setPadding(0, dp(12), 0, dp(3));
        content.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Learned IR Signal")
                .setView(scroll)
                .setNegativeButton("Discard", null)
                .setNeutralButton("Copy full report",
                        (d, w) -> copyText("IR learning report", report))
                .setPositiveButton("Save button", null)
                .create();
        dialog.setOnShowListener(v ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
                    if (saveLearnedButton(pronto,
                            buttonName.getText().toString().trim(),
                            targetSpinner.getSelectedItemPosition(),
                            remoteName.getText().toString().trim(),
                            buttonName, remoteName)) {
                        dialog.dismiss();
                        IrplusCodec.Remote saved = current();
                        if (saved != null) showLearningChoices(saved);
                    }
                }));
        dialog.show();
    }

    private boolean saveLearnedButton(String pronto, String label, int destination,
                                      String newName, EditText labelField,
                                      EditText remoteField) {
        if (label.length() < 1 || label.length() > 40) {
            labelField.setError("Enter a button name (1-40 characters)");
            return false;
        }
        if (destination == 0 && (newName.length() < 1 || newName.length() > 60)) {
            remoteField.setError("Enter a remote name (1-60 characters)");
            return false;
        }
        if (destination == 0 && remotes.size() >= 100) {
            toast("The library limit is 100 remotes.");
            return false;
        }
        if (destination > remotes.size() || destination < 0) return false;
        // Validate any provided code again before changing local state.
        try {
            IrplusCodec.decodePronto(pronto);
        } catch (IllegalArgumentException bad) {
            toast("Invalid captured code: " + bad.getMessage());
            return false;
        }
        boolean created = destination == 0;
        IrplusCodec.Remote target = created
                ? new IrplusCodec.Remote("", newName)
                : remotes.get(destination - 1);
        if (target.items.size() >= 500) {
            toast("This remote has reached the 500-button limit.");
            return false;
        }
        for (IrplusCodec.Item item : target.items) {
            if (!item.space && item.label.equalsIgnoreCase(label)) {
                labelField.setError("That button name already exists in this remote");
                return false;
            }
        }
        IrplusCodec.Item learned = new IrplusCodec.Item(label, pronto, 6, false);
        if (created) remotes.add(target);
        target.items.add(learned);
        try {
            saveRemotes();
            selectedDevice = remotes.indexOf(target);
            refreshDevices();
            setStatus("Auto-saved '" + label + "' to " + target.displayName()
                    + ". Ready for IRplus export.");
            toast("IR button saved to your phone");
            return true;
        } catch (Exception error) {
            target.items.remove(learned);
            if (created) remotes.remove(target);
            toast("Could not save: " + error.getMessage());
            return false;
        }
    }

    private boolean previewTransmitting;
    private void transmitPreview(String pronto) {
        if(previewTransmitting){toast("IR busy — try again");return;}
        final boolean usb=TransmitterSettings.useUsb(this);
        final UsbManager manager=TransmitterSettings.manager(this);
        final UsbDevice dongle=TransmitterSettings.device(this);
        if(usb){
            if(dongle==null){toast("Ocrustar USB selected but not connected.");return;}
            if(!manager.hasPermission(dongle)){OcrustarUsbLearner.requestPermission(this,manager,dongle);toast("Grant USB access, then tap the test command again.");return;}
        }else if(irManager==null||!irManager.hasIrEmitter()){toast("Phone IR unavailable.");return;}
        final IrplusCodec.Signal signal;
        try{signal=IrplusCodec.decodePronto(pronto);}catch(IllegalArgumentException bad){toast("Cannot transmit: "+bad.getMessage());return;}
        previewTransmitting=true;
        new Thread(()->{
            String message;
            try{
                if(usb)message=OcrustarUsbLearner.transmitD552(manager,dongle,signal);
                else {irManager.transmit(signal.carrierHz,signal.microseconds);message="Phone IR sent — check the target equipment";}
            }catch(RuntimeException e){message="IR test failed: "+e.getMessage();}
            final String result=message;
            runOnUiThread(()->{
                previewTransmitting=false;
                if(isFinishing()||isDestroyed())return;
                setStatus(result);
                if(result.startsWith("IR test failed"))new AlertDialog.Builder(this).setTitle("Transmission diagnostic").setMessage(result).setPositiveButton("OK",null).show();
                else toast(result);
            });
        },"IrStudioOneShotTest").start();
    }

    private void manageRemote(IrplusCodec.Remote remote) {
        new AlertDialog.Builder(this)
                .setTitle(remote.displayName())
                .setItems(new String[]{"Rename remote", "Duplicate styled remote", "Export styled remote", "Delete remote"}, (d, choice) -> {
                    if (choice == 0) renameRemote(remote);
                    else if (choice == 1) duplicateStyled(remote);
                    else if (choice == 2) openStyledExport();
                    else deleteRemote(remote);
                }).show();
    }

    private static String graphicalStyleKey(IrplusCodec.Remote remote) throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(
                IrplusCodec.write(remote).getBytes(StandardCharsets.UTF_8));
        return "style_" + android.util.Base64.encodeToString(digest,
                android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
    }

    private String graphicalStyle(IrplusCodec.Remote remote) throws Exception {
        return appearancePreferences().getString(graphicalStyleKey(remote), "");
    }

    private boolean remoteNameExists(String manufacturer, String model) {
        for (IrplusCodec.Remote r : remotes)
            if (r.manufacturer.equalsIgnoreCase(manufacturer) && r.model.equalsIgnoreCase(model)) return true;
        return false;
    }

    private IrplusCodec.Remote uniqueRemoteCopy(IrplusCodec.Remote source, boolean forceCopy) {
        String model = source.model;
        String candidate = model;
        if (forceCopy || remoteNameExists(source.manufacturer, candidate)) {
            String stem = model.isEmpty() ? "Remote" : model;
            if (stem.length() > 45) stem = stem.substring(0, 45);
            candidate = stem + " (copy)";
            for (int n=2; remoteNameExists(source.manufacturer, candidate); n++)
                candidate = stem + " (copy " + n + ")";
        }
        IrplusCodec.Remote copy = new IrplusCodec.Remote(source.manufacturer, candidate);
        copy.items.addAll(source.items);
        return copy;
    }

    private void addStyledRemote(IrplusCodec.Remote source, String style, boolean forceCopy) throws Exception {
        if (remotes.size() >= 100) throw new IllegalArgumentException("Library is full (100 remotes).");
        if (!style.isEmpty()) {
            if (style.length() > 150000) throw new IllegalArgumentException("Style is too large.");
            new JSONObject(style);
        }
        IrplusCodec.Remote copy = uniqueRemoteCopy(source, forceCopy);
        String key = graphicalStyleKey(copy);
        android.content.SharedPreferences prefs = appearancePreferences();
        String previous = prefs.getString(key, null);
        int selectedBefore = selectedDevice;
        remotes.add(copy);
        boolean saved = false;
        try {
            if (libraryJson().getBytes(StandardCharsets.UTF_8).length > 2_000_000)
                throw new IllegalArgumentException("Combined library exceeds 2 MB.");
            android.content.SharedPreferences.Editor edit = prefs.edit();
            if (style.isEmpty()) edit.remove(key); else edit.putString(key, style);
            if (!edit.commit()) throw new IllegalStateException("Could not save appearance.");
            saveRemotes(); saved = true;
            selectedDevice = remotes.size() - 1;
            refreshDevices();
            setStatus("Added " + copy.displayName() + " with its styled layout.");
        } catch (Exception error) {
            remotes.remove(copy); selectedDevice = selectedBefore;
            android.content.SharedPreferences.Editor restore = prefs.edit();
            if (previous == null) restore.remove(key); else restore.putString(key, previous);
            restore.commit();
            if (saved) saveRemotes();
            refreshDevices();
            throw error;
        }
    }

    private void duplicateStyled(IrplusCodec.Remote remote) {
        try { addStyledRemote(remote, graphicalStyle(remote), true); }
        catch (Exception e) { toast("Duplicate failed: " + e.getMessage()); }
    }

    private void openStyledExport() {
        if (current() == null) { toast("Select a remote first."); return; }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/json");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "IRRS-" + current().displayName().replaceAll("[^a-zA-Z0-9._-]", "_") + ".irrs.json");
        startActivityForResult(intent, EXPORT_STYLED);
    }

    private void openStyledImport() {
        new AlertDialog.Builder(this).setTitle("Import styled IRRS remote")
                .setMessage("Choose a previously exported .irrs.json file. This adds a remote without replacing your existing ones. You can cancel here, or use Android Back to leave the file picker without importing.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Choose file", (dialog, which) -> {
                    showWorkshop();
                    launchRemotePending = false;
                    // The system picker needs normal Android navigation, not immersive remote mode.
                    getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                    getWindow().getDecorView().setSystemUiVisibility(0);
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        getWindow().setDecorFitsSystemWindows(true);
                        android.view.WindowInsetsController controller = getWindow().getInsetsController();
                        if (controller != null) controller.show(android.view.WindowInsets.Type.systemBars());
                    }
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.setType("*/*");
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    try { startActivityForResult(intent, IMPORT_STYLED); }
                    catch (android.content.ActivityNotFoundException error) {
                        setStatus("No Android file picker available.");
                        toast("No file picker available.");
                    }
                }).show();
    }

    private void exportStyled(Uri uri) throws Exception {
        IrplusCodec.Remote remote = current();
        if (remote == null) throw new IllegalStateException("No remote selected.");
        JSONObject record = new JSONObject();
        record.put("format", "IRRS-styled-remote-v1");
        record.put("remote", new JSONArray(libraryJson(java.util.Collections.singletonList(remote))).getJSONObject(0));
        record.put("style", graphicalStyle(remote));
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IllegalStateException("Cannot write destination.");
            output.write(record.toString().getBytes(StandardCharsets.UTF_8));
        }
        setStatus("Styled remote exported. External icon packs must be installed on the receiving phone.");
    }

    private void importStyled(Uri uri) throws Exception {
        final JSONObject record;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IllegalStateException("Cannot open styled remote.");
            record = new JSONObject(new String(readBackupEntry(input, 3_000_000), StandardCharsets.UTF_8));
        }
        if (!"IRRS-styled-remote-v1".equals(record.optString("format")))
            throw new IllegalArgumentException("Not an IRRS styled remote file.");
        final IrplusCodec.Remote source = parseLibraryJson(new JSONArray().put(record.getJSONObject("remote")).toString()).get(0);
        final String style = record.getString("style");
        if (!style.isEmpty()) {
            if (style.length() > 150000) throw new IllegalArgumentException("Style is too large.");
            new JSONObject(style);
        }
        new AlertDialog.Builder(this).setTitle("Import styled remote?")
                .setMessage("Add " + source.displayName() + " to this library? Existing remotes will not be replaced. A copy name is used if needed.")
                .setNegativeButton("Cancel", null).setPositiveButton("Import", (d,w) -> {
                    try { addStyledRemote(source, style, false); }
                    catch (Exception e) { toast("Styled import failed: " + e.getMessage()); }
                }).show();
    }

    private void renameRemote(IrplusCodec.Remote remote) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(remote.model);
        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Rename remote")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(v ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.length() > 60) {
                        input.setError("Enter 1-60 characters");
                        return;
                    }
                    int index = remotes.indexOf(remote);
                    if (index < 0) return;
                    IrplusCodec.Remote renamed = new IrplusCodec.Remote(
                            remote.manufacturer, name);
                    renamed.items.addAll(remote.items);
                    remotes.set(index, renamed);
                    try {
                        saveRemotes();
                        selectedDevice = index;
                        refreshDevices();
                        dialog.dismiss();
                    } catch (Exception error) {
                        remotes.set(index, remote);
                        toast("Rename failed: " + error.getMessage());
                    }
                }));
        dialog.show();
    }

    private void deleteRemote(IrplusCodec.Remote remote) {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + remote.displayName() + "?")
                .setMessage("This deletes this remote and its buttons from the "
                        + "phone's local library. You can export a backup first. "
                        + "Nothing is erased from the Harmony 300.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete remote", (d, w) -> {
                    int index = remotes.indexOf(remote);
                    if (index < 0) return;
                    remotes.remove(index);
                    try {
                        saveRemotes();
                        selectedDevice = Math.max(0,
                                Math.min(index, remotes.size() - 1));
                        refreshDevices();
                        setStatus("Remote removed from the local phone library.");
                    } catch (Exception error) {
                        remotes.add(index, remote);
                        toast("Delete failed: " + error.getMessage());
                    }
                }).show();
    }

    private void editLearnedButton(IrplusCodec.Remote remote, IrplusCodec.Item item) {
        if (item.space) {
            showLayoutEditor();
            return;
        }
        String details = item.captures.size() + " capture(s)  •  " + item.sampleStatus();
        new AlertDialog.Builder(this)
                .setTitle(item.label + " — " + details)
                .setItems(new String[]{
                        "Learn / add another sample",
                        "Undo last capture",
                        "Clear all captures (keep button)",
                        "Choose best match",
                        "Rename button",
                        "Delete button"
                }, (d, choice) -> {
                    switch (choice) {
                        case 0: startLearning(remote, item); break;
                        case 1: changeCaptures(remote, item, 1); break;
                        case 2: changeCaptures(remote, item, 2); break;
                        case 3: changeCaptures(remote, item, 3); break;
                        case 4: renameButton(remote, item); break;
                        case 5: deleteButton(remote, item); break;
                        default: break;
                    }
                }).show();
    }

    private void changeCaptures(IrplusCodec.Remote remote,
                                IrplusCodec.Item item, int action) {
        if (item.captures.isEmpty()) {
            toast("This button has no saved samples.");
            return;
        }
        if (action == 2) {
            new AlertDialog.Builder(this)
                    .setTitle("Clear captured signals?")
                    .setMessage("Clear all " + item.captures.size()
                            + " sample(s) from '" + item.label
                            + "'? The button and its layout will stay. "
                            + "This changes only the Android library, not a remote.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear samples", (d, w) ->
                            changeCapturesConfirmed(remote, item, action))
                    .show();
        } else if (action == 1) {
            new AlertDialog.Builder(this)
                    .setTitle("Undo last capture?")
                    .setMessage("Remove only the newest sample from '"
                            + item.label + "'?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Undo", (d, w) ->
                            changeCapturesConfirmed(remote, item, action))
                    .show();
        } else changeCapturesConfirmed(remote, item, action);
    }

    private void changeCapturesConfirmed(IrplusCodec.Remote remote,
                                         IrplusCodec.Item item, int action) {
        IrplusCodec.Item replacement;
        switch (action) {
            case 1: replacement = item.removeLastCapture(); break;
            case 2: replacement = item.clearCaptures(); break;
            case 3: replacement = item.selectBestCapture(); break;
            default: return;
        }
        if (replaceButtonAndSave(remote, item, replacement)) {
            setStatus("'" + item.label + "': " + replacement.sampleStatus()
                    + ", " + replacement.captures.size()
                    + " saved sample(s). Button retained.");
        }
    }

    private void renameButton(IrplusCodec.Remote remote, IrplusCodec.Item item) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(item.label);
        input.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Rename button")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(v ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.length() > 40) {
                        input.setError("Enter 1-40 characters");
                        return;
                    }
                    for (IrplusCodec.Item other : remote.items) {
                        if (other != item && !other.space
                                && other.label.equalsIgnoreCase(name)) {
                            input.setError("This name is already used");
                            return;
                        }
                    }
                    int index = remote.items.indexOf(item);
                    if (index < 0) return;
                    remote.items.set(index, item.withLabel(name));
                    try {
                        saveRemotes();
                        renderRemote();
                        dialog.dismiss();
                    } catch (Exception error) {
                        remote.items.set(index, item);
                        toast("Rename failed: " + error.getMessage());
                    }
                }));
        dialog.show();
    }

    private void deleteButton(IrplusCodec.Remote remote, IrplusCodec.Item item) {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + item.label + "?")
                .setMessage("This removes the button from the phone's library. "
                        + "It does not change the Harmony or other equipment.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    int index = remote.items.indexOf(item);
                    if (index < 0) return;
                    remote.items.remove(index);
                    try {
                        saveRemotes();
                        renderRemote();
                        setStatus("Deleted " + item.label + " from the local library.");
                    } catch (Exception error) {
                        remote.items.add(index, item);
                        toast("Delete failed: " + error.getMessage());
                    }
                }).show();
    }

    private void copyText(String label, String value) {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, value));
            toast("Copied to clipboard");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void showLibraryBackupMenu() {
        new AlertDialog.Builder(this)
                .setTitle("IR library backup")
                .setMessage("Save every remote, button, layout width and captured "
                        + "sample and graphical appearance as a ZIP backup. "
                        + "Older JSON backups are still supported. Install any external icon packs on the receiving phone.")
                .setPositiveButton("Back up library", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.setType("application/zip");
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.putExtra(Intent.EXTRA_TITLE,
                            "IR-Remote-Studio-Android-library.zip");
                    startActivityForResult(intent, BACKUP_LIBRARY);
                })
                .setNeutralButton("Restore backup", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.setType("*/*");
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(intent, RESTORE_LIBRARY);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // Material textures are procedural assets bundled with the app; the selected
    // material, layout, text, colors and icon references are in remote_mode.
    private static boolean portableAppearanceKey(String key) {
        return key.matches("style_[A-Za-z0-9_-]{43}=")
                || key.equals("picker_tiles_v1") || key.equals("app_appearance_v1")
                || key.equals("icon_manager_v1");
    }

    private android.content.SharedPreferences appearancePreferences() {
        return getSharedPreferences("remote_mode", MODE_PRIVATE);
    }

    private JSONObject appearanceJson() throws Exception {
        JSONObject result = new JSONObject();
        for (java.util.Map.Entry<String, ?> e : appearancePreferences().getAll().entrySet()) {
            if (portableAppearanceKey(e.getKey()) && e.getValue() instanceof String)
                result.put(e.getKey(), e.getValue());
        }
        return result;
    }

    private static JSONObject validatedAppearance(String raw) throws Exception {
        JSONObject obj = new JSONObject(raw);
        java.util.Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = obj.get(key);
            if (!portableAppearanceKey(key) || !(value instanceof String))
                throw new IllegalArgumentException("Invalid appearance entry.");
            String text = (String) value;
            if (text.length() > 150000) throw new IllegalArgumentException("Appearance entry too large.");
            if (key.equals("app_appearance_v1")) {
                if (!text.matches("[a-z-]{1,40}")) throw new IllegalArgumentException("Invalid app finish.");
            } else new JSONObject(text);
        }
        return obj;
    }

    private void applyAppearance(JSONObject obj) throws Exception {
        android.content.SharedPreferences prefs = appearancePreferences();
        android.content.SharedPreferences.Editor edit = prefs.edit();
        for (String key : prefs.getAll().keySet())
            if (portableAppearanceKey(key)) edit.remove(key);
        java.util.Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            edit.putString(key, obj.getString(key));
        }
        if (!edit.commit()) throw new IllegalStateException("Could not save appearance settings.");
    }

    private void writeLibraryZip(OutputStream output) throws Exception {
        byte[] library = libraryJson().getBytes(StandardCharsets.UTF_8);
        byte[] appearance = appearanceJson().toString().getBytes(StandardCharsets.UTF_8);
        if (library.length > 2000000 || appearance.length > 20000000)
            throw new IllegalArgumentException("Library or appearance exceeds backup size limit.");
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(output)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("library.json"));
            zip.write(library); zip.closeEntry();
            zip.putNextEntry(new java.util.zip.ZipEntry("appearance.json"));
            zip.write(appearance); zip.closeEntry();
        }
    }

    private static byte[] readBackupEntry(InputStream input, int max) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = input.read(buf)) != -1) {
            if (n > max - out.size()) throw new IllegalArgumentException("Backup entry too large.");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private void restoreLibraryFromDocument(Uri uri) throws Exception {
        byte[] raw = null;
        JSONObject restoredAppearance = null;
        try (InputStream source = getContentResolver().openInputStream(uri)) {
            if (source == null) throw new IllegalStateException("Cannot open backup file.");
            java.io.BufferedInputStream input = new java.io.BufferedInputStream(source);
            input.mark(4);
            int first = input.read(), second = input.read();
            input.reset();
            if (first == 'P' && second == 'K') {
                try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(input)) {
                    java.util.zip.ZipEntry entry;
                    while ((entry = zip.getNextEntry()) != null) {
                        if (entry.getName().equals("library.json") && raw == null)
                            raw = readBackupEntry(zip, 2_000_000);
                        else if (entry.getName().equals("appearance.json") && restoredAppearance == null)
                            restoredAppearance = validatedAppearance(new String(readBackupEntry(zip, 20_000_000), StandardCharsets.UTF_8));
                        else throw new IllegalArgumentException("Unexpected or duplicate backup entry.");
                        zip.closeEntry();
                    }
                }
                if (raw == null || restoredAppearance == null)
                    throw new IllegalArgumentException("Incomplete library ZIP.");
            } else raw = readLimited(input, 2_000_000);
        }
        final JSONObject incomingAppearance = restoredAppearance;
        final List<IrplusCodec.Remote> incoming = parseLibraryJson(
                new String(raw, StandardCharsets.UTF_8));
        new AlertDialog.Builder(this)
                .setTitle("Replace local library?")
                .setMessage("This backup contains " + incoming.size()
                        + " remote(s). It will replace the current Android library. "
                        + "A local recovery copy will be written first.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restore", (d, w) -> {
                    List<IrplusCodec.Remote> old = new ArrayList<>(remotes);
                    int previousSelected = selectedDevice;
                    JSONObject oldAppearance = null;
                    boolean changed = false;
                    try {
                        oldAppearance = appearanceJson();
                        try (OutputStream recovery = new FileOutputStream(new File(getFilesDir(), "library-before-restore.zip"))) {
                            writeLibraryZip(recovery);
                        }
                        File currentFile = new File(getFilesDir(), "remotes.json");
                        if (currentFile.exists()) {
                            File backup = new File(getFilesDir(),
                                    "remotes-before-restore.json");
                            try (InputStream input = new FileInputStream(currentFile);
                                 OutputStream output = new FileOutputStream(backup)) {
                                byte[] block = new byte[8192];
                                int n;
                                while ((n = input.read(block)) != -1) {
                                    output.write(block, 0, n);
                                }
                                output.flush();
                            }
                        }
                        changed = true;
                        remotes.clear();
                        remotes.addAll(incoming);
                        selectedDevice = 0;
                        saveRemotes();
                        if (incomingAppearance != null) applyAppearance(incomingAppearance);
                        refreshDevices();
                        setStatus("Restored " + incoming.size()
                                + " remote(s), capture samples" + (incomingAppearance != null ? " and appearance." : "."));
                    } catch (Exception error) {
                        remotes.clear();
                        remotes.addAll(old);
                        selectedDevice = previousSelected;
                        if (changed) {
                            try { saveRemotes(); if (oldAppearance != null) applyAppearance(oldAppearance); }
                            catch (Exception rollback) {
                                toast("Recovery ZIP saved; rollback could not be completed: " + rollback.getMessage());
                            }
                        }
                        refreshDevices();
                        toast("Restore failed; previous library retained: "
                                + error.getMessage());
                    }
                }).show();
    }

    private void importDatabaseRemote(IrplusCodec.Remote remote) {
        BatchRemoteImport batch=new BatchRemoteImport(new ArrayList<>(remotes));
        batch.add(java.util.Collections.singletonList(remote));
        if(batch.added.isEmpty()){toast(batch.duplicates>0?"Remote already in library.":"Library limit reached.");return;}
        int before=remotes.size(),previous=selectedDevice;
        remotes.add(uniqueRemoteCopy(batch.added.get(0),false));
        try {
            if(libraryJson().getBytes(StandardCharsets.UTF_8).length>2_000_000)throw new IllegalArgumentException("Combined library exceeds 2 MB");
            saveRemotes();selectedDevice=before;refreshDevices();setStatus("Database remote imported. Available offline.");
            openGraphicalRemote(false);
        }catch(Exception e){remotes.subList(before,remotes.size()).clear();selectedDevice=previous;refreshDevices();toast("Import failed: "+e.getMessage());}
    }

    private void openImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Some Android file providers classify .irplus as an unknown MIME type.
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, IMPORT_DEVICE);
    }

    private void importRemoteFiles(List<Uri> files) {
        if (files.size() > 100) {
            toast("Select up to 100 files per import.");
            return;
        }
        final List<IrplusCodec.Remote> existing = new ArrayList<>(remotes);
        final android.app.ProgressDialog progress = new android.app.ProgressDialog(this);
        progress.setTitle("Importing IRplus remotes");
        progress.setMessage("Reading selected files…");
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(files.size());
        progress.setCancelable(false);
        progress.show();
        new Thread(() -> {
            final BatchRemoteImport batch = new BatchRemoteImport(existing);
            final List<String> issues = new ArrayList<>();
            int count = 0;
            for (Uri uri : files) {
                if (isDestroyed() || isFinishing()) break;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IllegalArgumentException("Cannot open file");
                    List<IrplusCodec.Remote> parsed = IrplusCodec.read(input);
                    batch.add(parsed);
                } catch (Exception error) {
                    String filename = uri.getLastPathSegment();
                    try (android.database.Cursor cursor = getContentResolver().query(uri,
                            new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (cursor != null && cursor.moveToFirst()) filename = cursor.getString(0);
                    } catch (Exception ignored) {}
                    if (filename == null) filename = "Selected file";
                    issues.add(filename + ": " + (error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage()));
                }
                final int completed = ++count;
                runOnUiThread(() -> { if (!isDestroyed() && progress.isShowing()) progress.setProgress(completed); });
            }
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                progress.dismiss();
                if (!remotes.equals(existing)) {
                    toast("Library changed during import. Please retry.");
                    return;
                }
                int before = remotes.size(), previous = selectedDevice;
                int imported = batch.added.size();
                if (imported > 0) {
                    remotes.addAll(batch.added);
                    try {
                        // Keep the same size limit used by startup/restore; do
                        // not create a library that cannot be loaded again.
                        if (libraryJson().getBytes(StandardCharsets.UTF_8).length > 2_000_000)
                            throw new IllegalArgumentException("Combined library exceeds 2 MB. Nothing was added.");
                        saveRemotes();
                        selectedDevice = before;
                        refreshDevices();
                    } catch (Exception error) {
                        remotes.subList(before, remotes.size()).clear();
                        selectedDevice = previous;
                        refreshDevices();
                        issues.add("Save failed: " + error.getMessage());
                        imported = 0;
                    }
                }
                int needsCapture = 0;
                if (imported > 0) for (IrplusCodec.Remote remote : batch.added)
                    for (IrplusCodec.Item item : remote.items)
                        if (!item.space && item.prontoHex.isEmpty()) needsCapture++;
                String summary = "Imported: " + imported + "\nButtons needing capture: " + needsCapture
                        + "\nExact duplicates skipped: "
                        + batch.duplicates + "\nLibrary limit skipped: " + batch.overLimit
                        + "\nFiles with errors: " + issues.size();
                if (!issues.isEmpty()) summary += "\n\n" + android.text.TextUtils.join("\n", issues);
                setStatus("Imported " + imported + " remote(s).");
                new AlertDialog.Builder(this).setTitle("Import results")
                        .setMessage(summary).setPositiveButton("OK", null).show();
            });
        }, "IrStudioBatchImport").start();
    }

    private void openExport() {
        IrplusCodec.Remote remote = current();
        if (remote == null) return;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/xml");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        String clean = remote.displayName().replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
        intent.putExtra(Intent.EXTRA_TITLE, (clean.isEmpty() ? "Remote" : clean) + ".irplus");
        startActivityForResult(intent, EXPORT_DEVICE);
    }

    private void openOcrustarExperiment() {
        IrplusCodec.Remote remote = current();
        if (remote == null) {
            toast("Create or select a remote with learned IR buttons first.");
            return;
        }
        // Check conversion before opening a document picker; no export file
        // should be created if data are invalid or contain mixed carriers.
        try {
            OcrustarUirExporter.export(remote);
        } catch (IllegalArgumentException issue) {
            new AlertDialog.Builder(this).setTitle("Cannot export UIR test data")
                    .setMessage(issue.getMessage())
                    .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Experimental Ocrustar data export")
                .setMessage("This saves a JSON record based on the documented "
                        + "ElkSmart/Ocrustar UIR data structure. We have NOT "
                        + "verified that the official Ocrustar app accepts "
                        + "files of this type, or that it offers a file-import "
                        + "option. The generated key IDs are placeholders. "
                        + "This does not upload anything, change any remote, "
                        + "or modify Ocrustar. Save a test file?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save test JSON", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.setType("application/json");
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    String clean = remote.displayName().replaceAll(
                            "[^a-zA-Z0-9._ -]", "_").trim();
                    intent.putExtra(Intent.EXTRA_TITLE,
                            (clean.isEmpty() ? "Remote" : clean)
                                    + "-Ocrustar-UIR-EXPERIMENT.json");
                    startActivityForResult(intent, EXPORT_OCRUSTAR_EXPERIMENT);
                }).show();
    }

    @Override @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == IMPORT_STYLED) {
                launchRemotePending = false;
                showWorkshop();
                setStatus("Styled import canceled.");
            }
            return;
        }
        if (requestCode == IMPORT_DEVICE) {
            java.util.LinkedHashSet<Uri> selected = new java.util.LinkedHashSet<>();
            android.content.ClipData clips = data.getClipData();
            if (clips != null) for (int i = 0; i < clips.getItemCount(); i++) {
                Uri uri = clips.getItemAt(i).getUri();
                if (uri != null) selected.add(uri);
            }
            if (data.getData() != null) selected.add(data.getData());
            if (!selected.isEmpty()) importRemoteFiles(new ArrayList<>(selected));
            return;
        }
        Uri uri = data.getData();
        if (uri == null) return;
        if (requestCode == IMPORT_U1_BACKUP) {
            File temporary = new File(getCacheDir(), "u1-import-pending.json");
            try {
                try (InputStream input = getContentResolver().openInputStream(uri);
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (input == null) throw new IllegalStateException("Cannot open U1 backup");
                    byte[] bytes = readLimited(input, 131072);
                    output.write(bytes);
                    output.flush();
                }
                U1Protocol.Signal restored = U1BackupStore.read(temporary);
                File saved = U1BackupStore.save(u1BackupFolder(), restored);
                setStatus("Imported U1 waveform backup: " + saved.getName()
                        + ". Use U1 Backups / Restore to add it to a library button.");
                showU1BackupActions(saved);
            } catch (Exception failure) {
                toast("U1 waveform import failed: " + failure.getMessage());
            } finally {
                if (temporary.exists()) temporary.delete();
            }
        } else if (requestCode == EXPORT_U1_BACKUP) {
            File backup = pendingU1BackupExport;
            pendingU1BackupExport = null;
            try {
                U1BackupStore.read(backup); // validate before sharing
                try (InputStream input = new FileInputStream(backup);
                     OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new IllegalStateException("Cannot write backup");
                    byte[] bytes = new byte[8192];
                    int n;
                    while ((n = input.read(bytes)) != -1) output.write(bytes, 0, n);
                    output.flush();
                }
                setStatus("U1 slot-8 waveform exported to JSON. "
                        + "This is NOT a complete U1 programming restore.");
            } catch (Exception failure) {
                toast("U1 backup export failed: " + failure.getMessage());
            }
        } else if (requestCode == EXPORT_STYLED || requestCode == IMPORT_STYLED) {
            try { if (requestCode == EXPORT_STYLED) exportStyled(uri); else importStyled(uri); }
            catch (Exception error) { toast("Styled remote transfer failed: " + error.getMessage()); }
        } else if (requestCode == BACKUP_LIBRARY) {
            try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new IllegalStateException("Cannot open backup destination.");
                writeLibraryZip(output);
                setStatus("Full Android library ZIP saved, including capture history and graphical appearance.");
            } catch (Exception error) {
                setStatus("Library backup failed: " + error.getMessage());
                toast("Backup failed: " + error.getMessage());
            }
        } else if (requestCode == RESTORE_LIBRARY) {
            try {
                restoreLibraryFromDocument(uri);
            } catch (Exception error) {
                new AlertDialog.Builder(this).setTitle("Invalid library backup")
                        .setMessage(error.getMessage()).setPositiveButton("OK", null)
                        .show();
            }
        } else if (requestCode == EXPORT_OCRUSTAR_EXPERIMENT) {
            try {
                IrplusCodec.Remote remote = current();
                if (remote == null) throw new IllegalArgumentException(
                        "The selected remote is no longer available.");
                String json = OcrustarUirExporter.export(remote);
                try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                    if (output == null) throw new IllegalArgumentException(
                            "Cannot write test JSON destination.");
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
                setStatus("Experimental Ocrustar UIR JSON saved. "
                        + "Official Ocrustar app import is NOT confirmed.");
            } catch (Exception problem) {
                setStatus("Ocrustar test export failed: " + problem.getMessage());
                toast("UIR test export failed: " + problem.getMessage());
            }
        } else if (requestCode == EXPORT_DEVICE) {
            try (OutputStream output = getContentResolver().openOutputStream(uri)) {
                if (output == null) throw new IllegalArgumentException("Cannot open output file.");
                IrplusCodec.Remote remote = current();
                if (remote == null) return;
                output.write(IrplusCodec.write(remote).getBytes(StandardCharsets.UTF_8));
                setStatus("Exported " + remote.displayName() + " as .irplus.");
            } catch (Exception exception) {
                setStatus("Export failed: " + exception.getMessage());
            }
        }
    }

    private static byte[] readLimited(InputStream input, int maxBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        int count;
        while ((count = input.read(block)) >= 0) {
            if (out.size() + count > maxBytes) {
                throw new IllegalArgumentException("Import is too large (maximum 2 MB).");
            }
            out.write(block, 0, count);
        }
        return out.toByteArray();
    }

    private String libraryJson() throws Exception { return libraryJson(remotes); }

    private String libraryJson(List<IrplusCodec.Remote> source) throws Exception {
        JSONArray array = new JSONArray();
        for (IrplusCodec.Remote r : source) {
            JSONObject entry = new JSONObject();
            entry.put("manufacturer", r.manufacturer);
            entry.put("model", r.model);
            JSONArray buttons = new JSONArray();
            for (IrplusCodec.Item item : r.items) {
                JSONObject b = new JSONObject();
                b.put("label", item.label);
                b.put("prontoHex", item.prontoHex);
                b.put("span", item.span);
                b.put("space", item.space);
                b.put("captures", new JSONArray(item.captures));
                b.put("selectedCapture", item.selectedCapture);
                buttons.put(b);
            }
            entry.put("items", buttons);
            array.put(entry);
        }
        return array.toString();
    }

    private void saveRemotes() throws Exception {
        File file = new File(getFilesDir(), "remotes.json");
        File temp = new File(getFilesDir(), "remotes.tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(libraryJson().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!temp.renameTo(file)) {
            throw new IllegalStateException("Cannot replace remote library file.");
        }
    }

    private List<IrplusCodec.Remote> parseLibraryJson(String raw) throws Exception {
        JSONArray rows = new JSONArray(raw);
        if (rows.length() > 100) {
            throw new IllegalArgumentException("Backup exceeds 100 remotes.");
        }
        List<IrplusCodec.Remote> loaded = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject d = rows.getJSONObject(i);
            IrplusCodec.Remote remote = new IrplusCodec.Remote(
                    d.optString("manufacturer", ""), d.optString("model", ""));
            JSONArray items = d.getJSONArray("items");
            if (items.length() > 500) {
                throw new IllegalArgumentException("Backup exceeds 500 buttons per remote.");
            }
            for (int j = 0; j < items.length(); j++) {
                JSONObject b = items.getJSONObject(j);
                int span = b.optInt("span", 6);
                if (span < 1 || span > 12) {
                    throw new IllegalArgumentException("Invalid button width in backup.");
                }
                String pronto = b.optString("prontoHex", "");
                JSONArray captures = b.optJSONArray("captures");
                if (captures == null) {
                    // Seamlessly migrate prior Android versions.
                    remote.items.add(new IrplusCodec.Item(
                            b.optString("label", ""), pronto, span,
                            b.optBoolean("space", false)));
                } else {
                    if (captures.length() > 100) {
                        throw new IllegalArgumentException("Too many captures on a button.");
                    }
                    List<String> signals = new ArrayList<>();
                    for (int k = 0; k < captures.length(); k++) {
                        String sample = captures.optString(k, "");
                        if (!sample.isEmpty()) {
                            IrplusCodec.decodePronto(sample);
                            signals.add(sample);
                        }
                    }
                    remote.items.add(new IrplusCodec.Item(
                            b.optString("label", ""), pronto, span,
                            b.optBoolean("space", false),
                            signals, b.optInt("selectedCapture", signals.size() - 1)));
                }
            }
            loaded.add(remote);
        }
        return loaded;
    }

    private void readSavedRemotes() {
        File file = new File(getFilesDir(), "remotes.json");
        if (!file.exists()) return;
        try (FileInputStream input = new FileInputStream(file)) {
            String data = new String(readLimited(input, 2_000_000),
                    StandardCharsets.UTF_8);
            remotes.addAll(parseLibraryJson(data));
        } catch (Exception error) {
            // Keep the file intact for recovery rather than overwrite it.
            Toast.makeText(this, "Saved remotes could not be read.",
                    Toast.LENGTH_LONG).show();
        }
    }

}
