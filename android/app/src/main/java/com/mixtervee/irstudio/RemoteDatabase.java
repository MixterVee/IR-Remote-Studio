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
        final String path,category,brand,model,source,aliases;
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
        }
        String title(){return brand+" "+model;}
        String searchText(){return (title()+" "+category+" "+aliases+" "+source).toLowerCase(Locale.ROOT);}
        String base(){return community?COMMUNITY_BASE:BASE;}
    }
    static String categoryName(String raw){
        switch(raw){
            case "TVs": case "TV": case "Television": return "TV";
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
    static void show(Activity host,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){
        List<Entry> all=new ArrayList<>();
        List<String> issues=new ArrayList<>();
        try{all.addAll(index(host.getAssets().open("flipper_catalog.txt")));}catch(Exception e){issues.add("Official catalog unavailable");}
        try{all.addAll(index(host.getAssets().open("community_ir_catalog.txt"),true));}catch(Exception e){issues.add("Community catalog unavailable");}
        if(all.isEmpty()){new AlertDialog.Builder(host).setMessage("Catalogs unavailable.").setPositiveButton("OK",null).show();return;}
        all.sort(Comparator.comparing((Entry e)->!e.confirmed).thenComparing(Entry::title,String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.source));
        LinearLayout layout=new LinearLayout(host);layout.setOrientation(1);int pad=(int)(16*host.getResources().getDisplayMetrics().density);layout.setPadding(pad,0,pad,0);
        TextView intro=new TextView(host);intro.setText("Two IR sources · "+all.size()+" indexed files (may overlap)\nBrowse offline; internet required to download. "+String.join(" · ",issues));layout.addView(intro);
        TreeSet<String> categories=new TreeSet<>();for(Entry e:all)categories.add(e.category);
        List<String> cats=new ArrayList<>();cats.add("All device types");cats.addAll(categories);
        Spinner category=new Spinner(host);ArrayAdapter<String> ca=new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,cats);category.setAdapter(ca);layout.addView(category);
        EditText search=new EditText(host);search.setSingleLine(true);search.setHint("Brand or model (optional)");layout.addView(search);
        TextView status=new TextView(host);layout.addView(status);
        ListView list=new ListView(host);layout.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        List<Entry> visible=new ArrayList<>();ArrayAdapter<String> rows=new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(rows);
        Runnable filter=()->{String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);String cat=(String)category.getSelectedItem();visible.clear();rows.clear();int count=0;
            for(Entry e:all){if(category.getSelectedItemPosition()!=0&&!e.category.equals(cat))continue;String hay=e.searchText();boolean match=true;for(String word:q.split("\\s+"))if(!hay.contains(word)){match=false;break;}if(!match)continue;count++;if(visible.size()<250){visible.add(e);rows.add(e.title()+(e.confirmed?" · tested on 65R6107":"")+"\n"+e.category+" · "+e.source);}}
            status.setText(count+" matches"+(count>250?" · showing first 250; narrow search":""));rows.notifyDataSetChanged();};
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("Remote Library").setView(layout).setNeutralButton("Source / license",(d,w)->notice(host)).setNegativeButton("Close",null).create();
        list.setOnItemClickListener((parent,view,pos,id)->{Entry e=visible.get(pos);dialog.dismiss();download(host,e,onImport,test);});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){filter.run();}public void afterTextChanged(Editable e){}});
        category.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){filter.run();}public void onNothingSelected(AdapterView<?> p){}});
        dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.85));filter.run();
    }
    static void notice(Activity host){
        String license="MIT · Copyright (c) Flipper Zero";
        try(InputStream in=host.getAssets().open("flipper_irdb_LICENSE.txt")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);license=out.toString("UTF-8");}catch(Exception ignored){}
        String communityLicense="CC0 1.0";
        try(InputStream in=host.getAssets().open("community_ir_LICENSE.txt")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);communityLicense=out.toString("UTF-8");}catch(Exception ignored){}
        new AlertDialog.Builder(host).setTitle("IR database sources").setMessage("Official Flipper IRDB\nhttps://github.com/flipperdevices/IRDB\nSnapshot: "+REV+"\n\n"+license+"\n\nCommunity Flipper-IRDB\nhttps://github.com/Lucaslhm/Flipper-IRDB\nSnapshot: "+COMMUNITY_REV+"\n\n"+communityLicense).setPositiveButton("OK",null).show();
    }
    private static void download(Activity host,Entry entry,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){
        ProgressDialog progress=ProgressDialog.show(host,"Downloading remote",entry.title(),true,false);
        new Thread(()->{HttpURLConnection conn=null;try{
            StringBuilder path=new StringBuilder();for(String seg:entry.path.split("/")){if(path.length()>0)path.append('/');path.append(Uri.encode(seg));}
            conn=(HttpURLConnection)new URL(entry.base()+path).openConnection();conn.setConnectTimeout(15000);conn.setReadTimeout(20000);conn.setInstanceFollowRedirects(false);
            if(conn.getResponseCode()!=200)throw new IOException("HTTP "+conn.getResponseCode());
            ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=conn.getInputStream()){byte[] buf=new byte[8192];for(int n;(n=in.read(buf))!=-1;){if(out.size()+n>2_000_000)throw new IOException("Remote too large");out.write(buf,0,n);}}
            IrplusCodec.Remote remote=FlipperIrCodec.read(out.toString("UTF-8"),entry.brand,entry.confirmed?"Roku TV (65R6107 tested)":entry.model);
            host.runOnUiThread(()->{if(host.isDestroyed()||host.isFinishing())return;progress.dismiss();preview(host,remote,onImport,test);});
        }catch(Exception e){host.runOnUiThread(()->{if(host.isDestroyed()||host.isFinishing())return;progress.dismiss();new AlertDialog.Builder(host).setTitle("Download failed").setMessage(e.getMessage()).setPositiveButton("Back to library",(d,w)->show(host,onImport,test)).setNegativeButton("Close",null).show();});}finally{if(conn!=null)conn.disconnect();}},"IRDB-download").start();
    }
    private static void preview(Activity host,IrplusCodec.Remote remote,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test){
        int count=0;for(IrplusCodec.Item i:remote.items)if(!i.prontoHex.isEmpty())count++;
        LinearLayout panel=new LinearLayout(host);panel.setOrientation(1);
        TextView summary=new TextView(host);summary.setPadding(24,12,24,12);summary.setText(count+" compatible / "+remote.items.size()+" buttons. Tap a compatible button to test using the selected IR transmitter (automatic, phone or USB). Unsupported buttons are retained without a signal.");panel.addView(summary);
        ListView list=new ListView(host);panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        List<String> names=new ArrayList<>();for(IrplusCodec.Item i:remote.items)names.add(i.label+(i.prontoHex.isEmpty()?" · needs capture":" · test"));
        list.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,names));
        list.setOnItemClickListener((p,v,pos,id)->{String signal=remote.items.get(pos).prontoHex;if(signal.isEmpty())Toast.makeText(host,"Unsupported or invalid signal",Toast.LENGTH_SHORT).show();else test.accept(signal);});
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle(remote.displayName()).setView(panel).setPositiveButton("Import remote",(d,w)->onImport.accept(remote)).setNeutralButton("Back",(d,w)->show(host,onImport,test)).setNegativeButton("Cancel",null).create();
        dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.8));dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(count>0);
    }
}
