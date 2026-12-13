package com.mixtervee.irstudio;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Offline snapshot index, HTTPS downloads only on explicit selection. */
final class RemoteDatabase {
    static final String REV="f7b15366521cc81ba11b341538f0097bddbb748b";
    static final String BASE="https://raw.githubusercontent.com/flipperdevices/IRDB/"+REV+"/";
    static final String COMMUNITY_REV="677dcea60a8bcfb4071062bbb6bf518768505628";
    static final String COMMUNITY_BASE="https://raw.githubusercontent.com/Lucaslhm/Flipper-IRDB/"+COMMUNITY_REV+"/";
    static final String CONFIRMED_PATH="TVs/Hisense/Hisense_RokuTV.ir";
    static final class Entry {
        final String path,category,brand,model,source,aliases,searchText,compactSearch;
        final boolean community,confirmed;
        Entry(String path){this(path,false);}
        Entry(String path,boolean community){
            this.path=path;this.community=community;String[] p=path.split("/");
            String filename=p[p.length-1].substring(0,p[p.length-1].length()-3);
            if(community){
                category=categoryName(p[0]);
                int b=p[0].equals("_Converted_")?p.length-2:p[0].equals("Car_Multimedia")&&p.length>=4?2:1;
                brand=(p.length>=3?p[Math.min(b,p.length-2)]:filename.split("_")[0]).replace('_',' ');
                String prefix=brand.replace(' ','_')+"_";
                model=(filename.regionMatches(true,0,prefix,0,prefix.length())?filename.substring(prefix.length()):filename).replace('_',' ');
                source="Community Flipper-IRDB";
            }else{
                category=categoryName(p[2]);brand=p[3].replace('_',' ');
                String prefix=p[3]+"_";model=(filename.startsWith(prefix)?filename.substring(prefix.length()):filename).replace('_',' ');
                source="Official Flipper IRDB";
            }
            confirmed=community&&CONFIRMED_PATH.equals(path);
            aliases=confirmed?"65R6107 HU-RCRUS-21G Roku TV":"";
            searchText=(title()+" "+category+" "+aliases+" "+source).toLowerCase(Locale.ROOT);
            compactSearch=compact(searchText);
        }
        String title(){return brand+" "+model;}
        String searchText(){return searchText;}
        String base(){return community?COMMUNITY_BASE:BASE;}
    }
    static String categoryName(String raw){
        switch(raw){
            case "TVs": case "TV": case "Television": case "Televisions": return "TV";
            case "ACs": case "Air_conditioner": return "Air conditioner";
            case "Audio_and_Video_Receivers": case "A_V_receiver": return "A/V receiver";
            case "_Converted_": return "Converted remotes (uncategorized)";
            default:return raw.replace('_',' ');
        }
    }
    static List<Entry> index(InputStream in)throws IOException{return index(in,false);}
    static List<Entry> index(InputStream in,boolean community)throws IOException{
        List<Entry> out=new ArrayList<>();try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            for(String s;(s=r.readLine())!=null;){
                String[] p=s.split("/");
                if(s.endsWith(".ir")&&!s.contains("..")&&!s.startsWith("/")&&
                    (community?p.length>=2:p.length==6&&s.startsWith("database/categories/")))out.add(new Entry(s,community));
            }
        }return out;
    }
    static final String ALL_TYPES="All device types", ALL_BRANDS="All manufacturers", ALL_MODELS="All models";
    static final class FinderState {
        String category=ALL_TYPES,brand=ALL_BRANDS,model=ALL_MODELS,query="";
        int firstVisible=0;
        RemoteTestLab lab;
    }
    static String compact(String s){
        String lower=s.toLowerCase(Locale.ROOT);StringBuilder out=new StringBuilder(lower.length());
        lower.codePoints().forEach(cp->{int type=Character.getType(cp);if(Character.isLetter(cp)||type==Character.DECIMAL_DIGIT_NUMBER||type==Character.LETTER_NUMBER||type==Character.OTHER_NUMBER)out.appendCodePoint(cp);});
        return out.toString();
    }
    static boolean categoryMatches(Entry e,String category){return ALL_TYPES.equals(category)||e.category.equalsIgnoreCase(category);}
    static boolean brandMatches(Entry e,String brand){return ALL_BRANDS.equals(brand)||e.brand.equalsIgnoreCase(brand);}
    static String modelLabel(Entry e){return e.confirmed?"65R6107 — Roku TV (tested)":e.model;}
    static boolean modelMatches(Entry e,String model){return ALL_MODELS.equals(model)||modelLabel(e).equalsIgnoreCase(model);}
    /** Compile the search once, not once per entry. Immutable for worker use. */
    static final class SearchQuery {
        final String[] words,normalized;
        SearchQuery(String query){
            words=query.toLowerCase(Locale.ROOT).trim().split("\\s+");
            normalized=new String[words.length];
            for(int i=0;i<words.length;i++)normalized[i]=compact(words[i]);
        }
        boolean matches(Entry e){
            for(int i=0;i<words.length;i++){
                if(words[i].isEmpty())continue;
                if(!e.searchText.contains(words[i])&&(normalized[i].isEmpty()||!e.compactSearch.contains(normalized[i])))return false;
            }
            return true;
        }
    }
    static boolean queryMatches(Entry e,String query){return new SearchQuery(query).matches(e);}
    static final class SearchResult {
        final int count;final List<Entry> visible;
        SearchResult(int count,List<Entry> visible){this.count=count;this.visible=visible;}
    }
    static SearchResult search(List<Entry> all,String category,String brand,String model,String query){
        SearchQuery q=new SearchQuery(query);
        List<Entry> visible=new ArrayList<>(250);int count=0;
        for(Entry e:all){
            if(Thread.currentThread().isInterrupted())return null;
            if(!categoryMatches(e,category)||!brandMatches(e,brand)||!modelMatches(e,model)||!q.matches(e))continue;
            count++;if(visible.size()<250)visible.add(e);
        }
        return new SearchResult(count,visible);
    }
    static List<String> manufacturerOptions(List<Entry> entries,String category){
        TreeSet<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(Entry e:entries)if(categoryMatches(e,category))names.add(e.brand);
        List<String> out=new ArrayList<>();out.add(ALL_BRANDS);out.addAll(names);return out;
    }
    static List<String> modelOptions(List<Entry> entries,String category,String brand){
        List<String> out=new ArrayList<>();out.add(ALL_MODELS);
        if(ALL_BRANDS.equals(brand))return out;
        TreeSet<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for(Entry e:entries)if(categoryMatches(e,category)&&brandMatches(e,brand))names.add(modelLabel(e));
        out.addAll(names);return out;
    }
    static boolean matches(Entry e,FinderState state){
        return categoryMatches(e,state.category)&&brandMatches(e,state.brand)&&modelMatches(e,state.model)&&queryMatches(e,state.query);
    }
    private static void setOptions(Activity host,Spinner spinner,List<String> values,String selected){
        ArrayAdapter<String> adapter=new ArrayAdapter<>(host,android.R.layout.simple_spinner_item,values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        int pos=0;for(int i=0;i<values.size();i++)if(values.get(i).equalsIgnoreCase(selected)){pos=i;break;}
        spinner.setSelection(pos,false);
    }
    private static String chosen(Spinner spinner,String fallback){Object value=spinner.getSelectedItem();return value==null?fallback:value.toString();}
    private static void label(LinearLayout parent,Activity host,String title){
        TextView label=new TextView(host);label.setText(title);label.setTextSize(12);label.setPadding(0,6,0,0);parent.addView(label);
    }
    static void show(Activity host,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){open(host,onImport,test,false);}
    static void showLab(Activity host,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){open(host,onImport,test,true);}
    private static final class Catalog {
        final List<Entry> entries;final List<String> issues;
        Catalog(List<Entry> entries,List<String> issues){this.entries=Collections.unmodifiableList(entries);this.issues=Collections.unmodifiableList(issues);}
    }
    private static volatile Catalog catalog;
    private static synchronized Catalog readCatalog(Context context){
        if(catalog!=null)return catalog;
        List<Entry> all=new ArrayList<>();List<String> issues=new ArrayList<>();
        try{all.addAll(index(context.getAssets().open("flipper_catalog.txt")));}catch(Exception e){issues.add("Official catalog unavailable");}
        try{all.addAll(index(context.getAssets().open("community_ir_catalog.txt"),true));}catch(Exception e){issues.add("Community catalog unavailable");}
        all.sort(Comparator.comparing((Entry e)->!e.confirmed).thenComparing(Entry::title,String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.source));
        Catalog loaded=new Catalog(all,issues);
        if(issues.isEmpty())catalog=loaded;
        return loaded;
    }
    private static void open(Activity host,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,boolean labFirst){
        if(host.isFinishing()||host.isDestroyed())return;
        if(catalog!=null){openLoaded(host,catalog,onImport,test,labFirst);return;}
        ProgressDialog progress=ProgressDialog.show(host,"Remote Finder","Loading local catalog…",true,false);
        Context context=host.getApplicationContext();
        new Thread(()->{
            Catalog loaded=readCatalog(context);
            host.runOnUiThread(()->{if(host.isDestroyed()||host.isFinishing())return;progress.dismiss();openLoaded(host,loaded,onImport,test,labFirst);});
        },"IRRS-catalog").start();
    }
    private static void openLoaded(Activity host,Catalog loaded,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,boolean labFirst){
        if(loaded.entries.isEmpty()){new AlertDialog.Builder(host).setMessage("Catalogs unavailable.").setPositiveButton("OK",null).show();return;}
        FinderState state=new FinderState();state.lab=RemoteTestLab.load(host);
        Runnable finder=()->showFinder(host,loaded.entries,loaded.issues,state,onImport,test);
        if(labFirst)state.lab.show(host,onImport,test,finder);else finder.run();
    }
    private static void showFinder(Activity host,List<Entry> all,List<String> issues,FinderState state,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){
        if(host.isFinishing()||host.isDestroyed())return;
        LinearLayout layout=new LinearLayout(host);layout.setOrientation(1);int pad=(int)(16*host.getResources().getDisplayMetrics().density);layout.setPadding(pad,0,pad,0);
        TextView intro=new TextView(host);intro.setText(all.size()+" indexed profiles · 2 sources · browse offline"+(issues.isEmpty()?"":"\n"+String.join(" · ",issues)));layout.addView(intro);
        TreeSet<String> categories=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);for(Entry e:all)categories.add(e.category);
        List<String> cats=new ArrayList<>();cats.add(ALL_TYPES);cats.addAll(categories);
        label(layout,host,"Device type");Spinner category=new Spinner(host);category.setContentDescription("Device type");layout.addView(category);setOptions(host,category,cats,state.category);
        label(layout,host,"Manufacturer");Spinner brand=new Spinner(host);brand.setContentDescription("Manufacturer");layout.addView(brand);setOptions(host,brand,manufacturerOptions(all,state.category),state.brand);
        label(layout,host,"Model / remote number");Spinner model=new Spinner(host);model.setContentDescription("Model or remote number");layout.addView(model);setOptions(host,model,modelOptions(all,state.category,state.brand),state.model);model.setEnabled(!ALL_BRANDS.equals(state.brand));
        EditText search=new EditText(host);search.setSingleLine(true);search.setHint("Search model, brand or keyword");search.setText(state.query);layout.addView(search);
        LinearLayout controls=new LinearLayout(host);controls.setGravity(Gravity.CENTER_VERTICAL);
        TextView status=new TextView(host);controls.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        Button reset=new Button(host);reset.setText("Reset");reset.setAllCaps(false);controls.addView(reset);layout.addView(controls);
        LinearLayout labControls=new LinearLayout(host);
        Button add=new Button(host);add.setText("Add candidates");add.setAllCaps(false);
        Button labButton=new Button(host);labButton.setText("Test Lab ("+state.lab.size()+")");labButton.setAllCaps(false);
        labControls.addView(add,new LinearLayout.LayoutParams(0,-2,1));labControls.addView(labButton,new LinearLayout.LayoutParams(0,-2,1));layout.addView(labControls);
        ListView list=new ListView(host);layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        List<Entry> visible=new ArrayList<>();ArrayAdapter<String> rows=new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,new ArrayList<>());rows.setNotifyOnChange(false);list.setAdapter(rows);
        // One cancellable worker per Finder window. The keyboard is never
        // blocked by catalog scans, and stale queries cannot replace new results.
        android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        java.util.concurrent.ExecutorService executor=java.util.concurrent.Executors.newSingleThreadExecutor();
        class Filter {
            long generation;boolean closed;Runnable pending;java.util.concurrent.Future<?> running;
            void request(long delay){
                if(closed)return;
                final long ticket=++generation;
                if(pending!=null)handler.removeCallbacks(pending);
                if(running!=null)running.cancel(true);
                final String cat=state.category,manufacturer=state.brand,mod=state.model,query=state.query;
                final int restore=state.firstVisible;
                add.setEnabled(false);list.setEnabled(false);status.setText("Searching…");
                pending=()->{
                    if(closed||generation!=ticket)return;
                    running=executor.submit(()->{
                        SearchResult result=search(all,cat,manufacturer,mod,query);
                        if(result==null)return;
                        handler.post(()->{
                            if(closed||generation!=ticket||host.isFinishing()||host.isDestroyed())return;
                            visible.clear();visible.addAll(result.visible);
                            rows.clear();
                            List<String> labels=new ArrayList<>(visible.size());
                            for(Entry e:visible)labels.add(e.confirmed?"Hisense 65R6107 — Roku TV (tested)\n"+e.source:e.title()+"\n"+e.category+" · "+e.source);
                            rows.addAll(labels);rows.notifyDataSetChanged();
                            status.setText(result.count+" matches"+(result.count>250?" · refine filters":result.count==0?" · try All models/types":""));
                            list.setEnabled(true);add.setEnabled(!visible.isEmpty()&&state.lab.size()<RemoteTestLab.MAX);
                            if(!visible.isEmpty())list.setSelection(Math.min(restore,visible.size()-1));
                        });
                    });
                };
                handler.postDelayed(pending,delay);
            }
            void close(){closed=true;generation++;if(pending!=null)handler.removeCallbacks(pending);if(running!=null)running.cancel(true);executor.shutdownNow();}
        }
        Filter filter=new Filter();
        Runnable updateModels=()->{setOptions(host,model,modelOptions(all,state.category,state.brand),state.model);model.setEnabled(!ALL_BRANDS.equals(state.brand));};
        Runnable updateBrands=()->{setOptions(host,brand,manufacturerOptions(all,state.category),state.brand);updateModels.run();};
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("Remote Finder").setView(layout).setNeutralButton("Sources",(d,w)->notice(host)).setNegativeButton("Close",null).create();
        dialog.setOnDismissListener(dismissed->filter.close());
        Runnable back=()->showFinder(host,all,issues,state,onImport,test);
        Runnable lab=()->state.lab.show(host,onImport,test,back);
        labButton.setOnClickListener(v->{state.firstVisible=list.getFirstVisiblePosition();dialog.dismiss();lab.run();});
        add.setOnClickListener(v->{
            if(!list.isEnabled()||visible.isEmpty())return;
            List<Entry> choices=new ArrayList<>(visible);
            choices.removeIf(e->state.lab.contains(e));
            if(choices.isEmpty()){Toast.makeText(host,"These candidates are already in Test Lab.",Toast.LENGTH_SHORT).show();return;}
            String[] names=new String[choices.size()];boolean[] checked=new boolean[choices.size()];
            for(int i=0;i<choices.size();i++){Entry e=choices.get(i);names[i]=e.title()+" · "+e.source;}
            AlertDialog choose=new AlertDialog.Builder(host).setTitle("Add candidates to Test Lab")
                    .setMultiChoiceItems(names,checked,(d,which,on)->checked[which]=on)
                    .setNeutralButton("Select all",null).setNegativeButton("Cancel",null).setPositiveButton("Download",null).create();
            choose.show();
            choose.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(button->{
                int room=RemoteTestLab.MAX-state.lab.size();
                if(choices.size()>room){Toast.makeText(host,"Too many matches. Select up to "+room+" or narrow the search.",Toast.LENGTH_LONG).show();return;}
                Arrays.fill(checked,true);for(int i=0;i<checked.length;i++)choose.getListView().setItemChecked(i,true);
            });
            choose.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
                List<Entry> selected=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])selected.add(choices.get(i));
                if(selected.isEmpty()){Toast.makeText(host,"Select at least one candidate.",Toast.LENGTH_SHORT).show();return;}
                if(selected.size()>RemoteTestLab.MAX-state.lab.size()){Toast.makeText(host,"Test Lab holds up to "+RemoteTestLab.MAX+" candidates.",Toast.LENGTH_LONG).show();return;}
                choose.dismiss();state.firstVisible=list.getFirstVisiblePosition();dialog.dismiss();
                state.lab.download(host,selected,lab);
            });
        });
        list.setOnItemClickListener((parent,view,pos,id)->{
            if(!list.isEnabled()||pos>=visible.size())return;Entry e=visible.get(pos);state.firstVisible=list.getFirstVisiblePosition();dialog.dismiss();
            if(state.lab.contains(e)){lab.run();return;}
            download(host,e,onImport,test,back,state.lab,lab);
        });
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){state.query=s.toString();state.firstVisible=0;filter.request(180);}public void afterTextChanged(Editable e){}});
        category.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){String next=chosen(category,ALL_TYPES);if(next.equals(state.category))return;state.category=next;state.brand=ALL_BRANDS;state.model=ALL_MODELS;state.firstVisible=0;updateBrands.run();filter.request(0);}public void onNothingSelected(AdapterView<?> p){}});
        brand.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){String next=chosen(brand,ALL_BRANDS);if(next.equals(state.brand))return;state.brand=next;state.model=ALL_MODELS;state.firstVisible=0;updateModels.run();filter.request(0);}public void onNothingSelected(AdapterView<?> p){}});
        model.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){String next=chosen(model,ALL_MODELS);if(next.equals(state.model))return;state.model=next;state.firstVisible=0;filter.request(0);}public void onNothingSelected(AdapterView<?> p){}});
        reset.setOnClickListener(v->{state.category=ALL_TYPES;state.brand=ALL_BRANDS;state.model=ALL_MODELS;state.query="";state.firstVisible=0;category.setSelection(0);updateBrands.run();search.setText("");filter.request(0);});
        // Keep finder open when reading source information.
        dialog.show();dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->notice(host));
        dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.9));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        layout.setFocusableInTouchMode(true);layout.requestFocus();
        filter.request(0);
    }
    static void notice(Activity host){
        String license="MIT · Copyright (c) Flipper Zero";
        try(InputStream in=host.getAssets().open("flipper_irdb_LICENSE.txt")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);license=out.toString("UTF-8");}catch(Exception ignored){}
        String communityLicense="CC0 1.0";
        try(InputStream in=host.getAssets().open("community_ir_LICENSE.txt")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);communityLicense=out.toString("UTF-8");}catch(Exception ignored){}
        new AlertDialog.Builder(host).setTitle("IR database sources").setMessage("Official Flipper IRDB\nhttps://github.com/flipperdevices/IRDB\nSnapshot: "+REV+"\n\n"+license+"\n\nCommunity Flipper-IRDB\nhttps://github.com/Lucaslhm/Flipper-IRDB\nSnapshot: "+COMMUNITY_REV+"\n\n"+communityLicense).setPositiveButton("OK",null).show();
    }
    /** Same pinned HTTPS sources for single previews and explicit Lab batch downloads. */
    static String fetchRaw(Entry entry)throws IOException{
        HttpURLConnection conn=null;
        try{
            StringBuilder path=new StringBuilder();for(String seg:entry.path.split("/")){if(path.length()>0)path.append('/');path.append(Uri.encode(seg));}
            conn=(HttpURLConnection)new URL(entry.base()+path).openConnection();conn.setConnectTimeout(15000);conn.setReadTimeout(20000);conn.setInstanceFollowRedirects(false);
            if(conn.getResponseCode()!=200)throw new IOException("HTTP "+conn.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()){byte[] buf=new byte[8192];for(int n;(n=in.read(buf))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Canceled");if(out.size()+n>2_000_000)throw new IOException("Remote too large");out.write(buf,0,n);}}
            return out.toString("UTF-8");
        }finally{if(conn!=null)conn.disconnect();}
    }
    static IrplusCodec.Remote decode(Entry entry,String raw){return FlipperIrCodec.read(raw,entry.brand,entry.confirmed?"Roku TV (65R6107 tested)":entry.model);}
    private static void download(Activity host,Entry entry,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,Runnable back,RemoteTestLab lab,Runnable openLab){
        ProgressDialog progress=ProgressDialog.show(host,"Downloading remote",entry.title(),true,false);
        new Thread(()->{try{
            String raw=fetchRaw(entry);IrplusCodec.Remote remote=decode(entry,raw);
            host.runOnUiThread(()->{if(host.isDestroyed()||host.isFinishing())return;progress.dismiss();preview(host,remote,onImport,test,back,()->{
                String message=lab.add(entry,raw);
                Toast.makeText(host,message,Toast.LENGTH_SHORT).show();openLab.run();
            });});
        }catch(Exception e){host.runOnUiThread(()->{if(host.isDestroyed()||host.isFinishing())return;progress.dismiss();new AlertDialog.Builder(host).setTitle("Download failed").setMessage(e.getMessage()).setPositiveButton("Back to finder",(d,w)->back.run()).setNegativeButton("Close",null).show();});}},"IRDB-download").start();
    }
    private static void preview(Activity host,IrplusCodec.Remote remote,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,Runnable back,Runnable addLab){
        int count=0;for(IrplusCodec.Item i:remote.items)if(!i.prontoHex.isEmpty())count++;
        LinearLayout panel=new LinearLayout(host);panel.setOrientation(1);
        TextView summary=new TextView(host);summary.setPadding(24,12,24,12);summary.setText(count+" compatible / "+remote.items.size()+" buttons. Tap a compatible button to test using the selected IR transmitter (automatic, phone or USB). Unsupported buttons are retained without a signal.");panel.addView(summary);
        ListView list=new ListView(host);panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        List<String> names=new ArrayList<>();for(IrplusCodec.Item i:remote.items)names.add(i.label+(i.prontoHex.isEmpty()?" · needs capture":" · test"));
        list.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,names));
        list.setOnItemClickListener((p,v,pos,id)->{String signal=remote.items.get(pos).prontoHex;if(signal.isEmpty())Toast.makeText(host,"Unsupported or invalid signal",Toast.LENGTH_SHORT).show();else test.accept(signal);});
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle(remote.displayName()).setView(panel).setPositiveButton("Add to Test Lab",(d,w)->addLab.run()).setNeutralButton("Save to My Remotes",(d,w)->confirmSave(host,remote,onImport,back)).setNegativeButton("Back",(d,w)->back.run()).create();
        dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.8));dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(count>0);dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(count>0);dialog.setOnCancelListener(d->back.run());
    }
    static void confirmSave(Activity host,IrplusCodec.Remote remote,Consumer<IrplusCodec.Remote> onImport,Runnable back){
        AlertDialog confirm=new AlertDialog.Builder(host).setTitle("Save to My Remotes?")
            .setMessage("Add "+remote.displayName()+" to your permanent library? Existing remotes are not replaced.")
            .setPositiveButton("Save",(d,w)->onImport.accept(remote))
            .setNegativeButton("Cancel",(d,w)->back.run()).create();
        confirm.setOnCancelListener(d->back.run());confirm.show();
    }
}
