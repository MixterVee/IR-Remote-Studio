package com.mixtervee.irstudio;

import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Separate, persistent scratch area. Only explicit Save can mutate the user's library. */
final class RemoteTestLab {
    static final int MAX=24, MAX_BYTES=3_000_000;
    private static final String PREFS="remote_test_lab", KEY="candidates_v1";
    private final android.content.SharedPreferences prefs;
    private final List<LabCandidate> candidates=new ArrayList<>();
    private RemoteTestLab(Activity host){prefs=host.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static RemoteTestLab load(Activity host){
        RemoteTestLab lab=new RemoteTestLab(host);
        String stored=lab.prefs.getString(KEY,"[]");
        try{
            JSONArray all=new JSONArray(stored);
            for(int i=0;i<all.length()&&lab.candidates.size()<MAX;i++){
                try{
                    JSONObject o=all.getJSONObject(i);
                    String path=o.getString("path"),raw=o.getString("raw");
                    boolean community=o.getBoolean("community");
                    String[] p=path.split("/");
                    if(path.contains("..")||path.startsWith("/")||!path.endsWith(".ir")||(community?p.length<2:p.length!=6||!path.startsWith("database/categories/")))continue;
                    LabCandidate c=new LabCandidate(new RemoteDatabase.Entry(path,community),raw);
                    if(c.testableCount()==0||lab.bytes()+raw.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)continue;
                    JSONArray states=o.optJSONArray("results");
                    if(states!=null)for(int k=0;k<Math.min(c.results.length,states.length());k++)c.mark(k,states.optInt(k,0));
                    lab.candidates.add(c);
                }catch(Exception ignored){}
            }
        }catch(Exception ignored){}
        return lab;
    }
    int size(){return candidates.size();}
    boolean contains(RemoteDatabase.Entry e){for(LabCandidate c:candidates)if(c.entry.community==e.community&&c.entry.path.equals(e.path))return true;return false;}
    private int bytes(){int total=0;for(LabCandidate c:candidates)total+=c.raw.getBytes(StandardCharsets.UTF_8).length;return total;}
    private boolean persist(){
        try{
            JSONArray out=new JSONArray();
            for(LabCandidate c:candidates){
                JSONObject o=new JSONObject();o.put("path",c.entry.path);o.put("community",c.entry.community);o.put("raw",c.raw);
                JSONArray states=new JSONArray();for(int state:c.results)states.put(state);o.put("results",states);out.put(o);
            }
            return prefs.edit().putString(KEY,out.toString()).commit();
        }catch(Exception error){return false;}
    }
    String add(RemoteDatabase.Entry e,String raw){
        if(contains(e))return "Already in Test Lab";
        if(size()>=MAX)return "Test Lab is full";
        if(bytes()+raw.getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)return "Test Lab storage limit reached";
        try{
            LabCandidate c=new LabCandidate(e,raw);
            if(c.testableCount()==0)return "No supported IR commands";
            String signature=LabCandidate.signature(c.remote);
            for(LabCandidate existing:candidates)if(signature.equals(LabCandidate.signature(existing.remote)))return "Duplicate codes: "+existing.remote.displayName();
            candidates.add(c);
            if(!persist()){candidates.remove(c);return "Could not save candidate";}
            return "Added to Test Lab";
        }catch(RuntimeException error){return "Invalid profile: "+error.getMessage();}
    }
    private static boolean alive(Activity host){return !host.isFinishing()&&!host.isDestroyed();}
    private static int dp(Activity host,int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private static void toast(Activity host,String s){Toast.makeText(host,s,Toast.LENGTH_SHORT).show();}
    private static LinearLayout panel(Activity host){LinearLayout p=new LinearLayout(host);p.setOrientation(1);int d=dp(host,16);p.setPadding(d,d/2,d,0);return p;}
    private static TextView info(Activity host,LinearLayout p,String s){TextView t=new TextView(host);t.setText(s);t.setPadding(0,0,0,dp(host,8));p.addView(t);return t;}
    private static Button button(Activity host,LinearLayout p,String title){Button b=new Button(host);b.setText(title);b.setAllCaps(false);p.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;}
    void download(Activity host,List<RemoteDatabase.Entry> entries,Runnable done){
        if(!alive(host))return;
        AtomicBoolean canceled=new AtomicBoolean(false);
        ProgressDialog progress=new ProgressDialog(host);progress.setTitle("Adding candidates");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);progress.setMax(entries.size());progress.setCancelable(false);
        progress.setButton(DialogInterface.BUTTON_NEGATIVE,"Stop",(DialogInterface.OnClickListener)null);
        progress.show();progress.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->{canceled.set(true);progress.setMessage("Stopping after the current request…");v.setEnabled(false);});
        new Thread(()->{
            // Fetch one candidate at a time. All model/persistence changes occur on UI thread.
            List<String> results=new ArrayList<>();
            for(int i=0;i<entries.size()&&!canceled.get()&&alive(host);i++){
                RemoteDatabase.Entry e=entries.get(i);final int n=i+1;
                host.runOnUiThread(()->{if(alive(host)){progress.setMessage(e.title());progress.setProgress(n-1);}});
                String raw=null,error=null;
                try{raw=RemoteDatabase.fetchRaw(e);}catch(Exception x){error=x.getMessage()==null?"Download failed":x.getMessage();}
                if(canceled.get()||!alive(host))break;
                final String data=raw,problem=error;
                java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
                host.runOnUiThread(()->{try{if(alive(host)&&!canceled.get()){results.add(e.title()+": "+(problem==null?add(e,data):problem));progress.setProgress(n);}}finally{latch.countDown();}});
                try{latch.await();}catch(InterruptedException x){Thread.currentThread().interrupt();break;}
            }
            host.runOnUiThread(()->{if(!alive(host))return;progress.dismiss();AlertDialog report=new AlertDialog.Builder(host).setTitle(canceled.get()?"Download stopped":"Candidate download complete")
                .setMessage(results.isEmpty()?"No candidates added.":String.join("\n\n",results)).setPositiveButton("Open Test Lab",(d,w)->done.run()).create();report.setOnCancelListener(d->done.run());report.show();});
        },"IRRS-Lab-download").start();
    }
    void show(Activity host,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,Runnable finder){
        if(!alive(host))return;
        LinearLayout p=panel(host);
        info(host,p,size()+" / "+MAX+" candidates · private workspace\nTap a candidate to test its buttons. Only Save to My Remotes adds it to your library.");
        if(candidates.isEmpty())info(host,p,"No candidates yet. Open Remote Finder and choose Add candidates.");
        LinearLayout buildRow=new LinearLayout(host);Button builder=button(host,buildRow,"Remote Builder");p.addView(buildRow);
        ListView list=new ListView(host);p.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        List<String> rows=new ArrayList<>();
        for(LabCandidate c:candidates)rows.add(c.remote.displayName()+"\n"+c.entry.source+" · "+c.count(LabCandidate.WORKS)+" work · "+c.count(LabCandidate.FAILS)+" fail · "+c.count(LabCandidate.UNTESTED)+" untested");
        list.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,rows));
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("Test Lab").setView(p).setPositiveButton("Remote Finder",(d,w)->finder.run()).setNegativeButton("Close",null).setNeutralButton("Clear Lab",null).create();
        Runnable back=()->show(host,onImport,test,finder);
        builder.setOnClickListener(v->{dialog.dismiss();RemoteBuilder.open(host,candidates,null,onImport,test,back);});
        list.setOnItemClickListener((parent,v,pos,id)->{if(pos<candidates.size()){LabCandidate c=candidates.get(pos);dialog.dismiss();candidate(host,c,onImport,test,back);}});
        dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.83));
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!candidates.isEmpty());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->new AlertDialog.Builder(host).setTitle("Clear Test Lab?").setMessage("Discard all candidates and test results. My Remotes is not affected.").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{
            List<LabCandidate> old=new ArrayList<>(candidates);candidates.clear();if(!persist()){candidates.addAll(old);toast(host,"Could not clear Test Lab.");return;}dialog.dismiss();back.run();
        }).show());
    }
    private void candidate(Activity host,LabCandidate c,Consumer<IrplusCodec.Remote> onImport,Consumer<String> test,Runnable back){
        if(!alive(host))return;
        LinearLayout p=panel(host);
        TextView summary=info(host,p,"");
        ListView list=new ListView(host);p.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(adapter);
        Runnable refresh=()->{
            summary.setText(c.entry.source+"\n"+c.count(LabCandidate.WORKS)+" work · "+c.count(LabCandidate.FAILS)+" fail · "+c.count(LabCandidate.UNTESTED)+" untested\nTap a button to send IR and record what the device actually did.");
            adapter.clear();for(int i=0;i<c.results.length;i++){
                String mark=!c.testable(i)?"Unsupported":c.results[i]==LabCandidate.WORKS?"✓ Works":c.results[i]==LabCandidate.FAILS?"✕ Doesn't work":"Not tested";
                adapter.add(c.remote.items.get(i).label+" · "+mark);
            }adapter.notifyDataSetChanged();
        };
        LinearLayout actions=new LinearLayout(host);Button remove=button(host,actions,"Discard");Button save=button(host,actions,"Save complete");p.addView(actions);
        LinearLayout buildRow=new LinearLayout(host);Button builder=button(host,buildRow,"Select buttons / Build remote");p.addView(buildRow);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle(c.remote.displayName()).setView(p).setNegativeButton("Back to Lab",(d,w)->back.run()).create();
        builder.setOnClickListener(v->{dialog.dismiss();RemoteBuilder.open(host,candidates,c,onImport,test,back);});
        list.setOnItemClickListener((parent,v,pos,id)->{
            if(!c.testable(pos)){toast(host,"No supported signal for this button.");return;}
            AlertDialog testDialog=new AlertDialog.Builder(host).setTitle(c.remote.items.get(pos).label)
                .setMessage("Tap Send IR, observe your equipment, then mark the result. You may send again if needed. An acknowledgment is not proof that your equipment responded.")
                .setPositiveButton("Works",(d,w)->mark(host,c,pos,LabCandidate.WORKS,refresh))
                .setNegativeButton("Doesn't work",(d,w)->mark(host,c,pos,LabCandidate.FAILS,refresh))
                .setNeutralButton("Send IR",null).create();
            testDialog.show();testDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->test.accept(c.remote.items.get(pos).prontoHex));
        });
        list.setOnItemLongClickListener((parent,v,pos,id)->{if(c.testable(pos)){mark(host,c,pos,LabCandidate.UNTESTED,refresh);return true;}return false;});
        remove.setOnClickListener(v->new AlertDialog.Builder(host).setTitle("Discard candidate?").setMessage("Remove this profile and its test results from Test Lab only.").setNegativeButton("Cancel",null).setPositiveButton("Discard",(d,w)->{
            int i=candidates.indexOf(c);if(i<0)return;candidates.remove(i);if(!persist()){candidates.add(i,c);toast(host,"Could not discard.");return;}dialog.dismiss();back.run();
        }).show());
        save.setOnClickListener(v->{
            // Preserve the complete selected profile; Remote Builder offers selective import.
            AlertDialog confirm=new AlertDialog.Builder(host).setTitle("Save complete candidate?")
                .setMessage("Save all buttons in "+c.remote.displayName()+" to My Remotes, including untested or failed buttons. The candidate and its test results stay in Test Lab. Existing remotes will not be replaced.")
                .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{dialog.dismiss();onImport.accept(c.remote);}).create();confirm.show();
        });
        dialog.setOnCancelListener(d->back.run());dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.85));refresh.run();
    }
    private void mark(Activity host,LabCandidate c,int pos,int value,Runnable refresh){
        int old=c.results[pos];c.mark(pos,value);
        if(!persist()){c.mark(pos,old);toast(host,"Could not save test result.");}refresh.run();
    }
}
