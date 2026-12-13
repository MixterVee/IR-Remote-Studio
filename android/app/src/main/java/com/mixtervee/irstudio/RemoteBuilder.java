package com.mixtervee.irstudio;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.util.*;
import java.util.function.Consumer;

/** Private persistent remote draft. The existing importer is called only after explicit Save. */
final class RemoteBuilder {
    private static final String PREF="remote_builder",KEY="draft_v1";
    private final Activity host;
    private final List<LabCandidate> candidates;
    private final Consumer<IrplusCodec.Remote> onSave;
    private final Consumer<String> test;
    private final Runnable back;
    private final SharedPreferences prefs;
    private final RemoteBuilderDraft draft=new RemoteBuilderDraft();
    private RemoteBuilder(Activity host,List<LabCandidate> candidates,Consumer<IrplusCodec.Remote> onSave,Consumer<String> test,Runnable back){
        this.host=host;this.candidates=new ArrayList<>(candidates);this.onSave=onSave;this.test=test;this.back=back;
        prefs=host.getSharedPreferences(PREF,Context.MODE_PRIVATE);load();
    }
    static void open(Activity host,List<LabCandidate> candidates,LabCandidate initial,Consumer<IrplusCodec.Remote> onSave,Consumer<String> test,Runnable back){
        RemoteBuilder builder=new RemoteBuilder(host,candidates,onSave,test,back);
        builder.show(initial);
    }
    private void load(){
        try{
            JSONObject o=new JSONObject(prefs.getString(KEY,"{}"));draft.manufacturer=o.optString("manufacturer");draft.model=o.optString("model");
            JSONArray a=o.optJSONArray("keys");if(a==null)return;
            for(int i=0;i<Math.min(a.length(),RemoteBuilderDraft.MAX);i++){
                JSONObject k=a.getJSONObject(i);String label=k.getString("label"),pronto=k.getString("pronto"),source=k.optString("source");
                int span=k.optInt("span",4),result=k.optInt("result",0);
                if(label.length()>100||label.trim().isEmpty()||span<1||span>12||draft.labelExists(label,-1)||draft.bytes()+label.length()+pronto.length()+source.length()>RemoteBuilderDraft.MAX_BYTES)continue;
                try{IrplusCodec.decodePronto(pronto);draft.keys.add(new RemoteBuilderDraft.Key(label,pronto,span,source,result));}catch(RuntimeException ignored){}
            }
        }catch(Exception ignored){}
    }
    private void persist(){
        try{
            JSONObject o=new JSONObject();o.put("manufacturer",draft.manufacturer);o.put("model",draft.model);
            JSONArray a=new JSONArray();
            for(RemoteBuilderDraft.Key k:draft.keys){JSONObject b=new JSONObject();b.put("label",k.label);b.put("pronto",k.pronto);b.put("source",k.source);b.put("span",k.span);b.put("result",k.result);a.put(b);}
            o.put("keys",a);prefs.edit().putString(KEY,o.toString()).apply();
        }catch(Exception e){toast("Could not store builder draft.");}
    }
    private void toast(String s){Toast.makeText(host,s,Toast.LENGTH_SHORT).show();}
    private int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private boolean alive(){return !host.isFinishing()&&!host.isDestroyed();}
    private static String status(int s){return s==LabCandidate.WORKS?"Works":s==LabCandidate.FAILS?"Failed":"Untested";}
    private Button button(LinearLayout row,String text){Button b=new Button(host);b.setAllCaps(false);b.setText(text);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;}
    private void show(LabCandidate initial){
        if(!alive())return;
        LinearLayout p=new LinearLayout(host);p.setOrientation(1);p.setPadding(dp(14),dp(8),dp(14),0);
        TextView summary=new TextView(host);p.addView(summary);
        EditText brand=new EditText(host);brand.setSingleLine(true);brand.setHint("Manufacturer (optional)");brand.setText(draft.manufacturer);brand.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});p.addView(brand);
        EditText name=new EditText(host);name.setSingleLine(true);name.setHint("New remote name");name.setText(draft.model);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});p.addView(name);
        LinearLayout row=new LinearLayout(host);Button add=button(row,"Add buttons");Button clear=button(row,"Clear draft");p.addView(row);
        ListView list=new ListView(host);p.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(host,android.R.layout.simple_list_item_1,new ArrayList<>());adapter.setNotifyOnChange(false);list.setAdapter(adapter);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("Remote Builder").setView(p)
            .setPositiveButton("Save to My Remotes",null).setNegativeButton("Back to Lab",null).create();
        Runnable sync=()->{draft.manufacturer=brand.getText().toString();draft.model=name.getText().toString();persist();};
        Runnable refresh=()->{
            summary.setText(draft.keys.size()+" / "+RemoteBuilderDraft.MAX+" buttons · tap a button to edit, move, test or remove.\nSources and Test Lab results stay unchanged.");
            List<String> labels=new ArrayList<>();for(RemoteBuilderDraft.Key k:draft.keys)labels.add(k.label+"\n"+status(k.result)+" · "+k.source);
            adapter.clear();adapter.addAll(labels);adapter.notifyDataSetChanged();
            clear.setEnabled(!draft.keys.isEmpty()||!draft.model.isEmpty()||!draft.manufacturer.isEmpty());
            add.setEnabled(!candidates.isEmpty()&&draft.keys.size()<RemoteBuilderDraft.MAX);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!draft.keys.isEmpty());
        };
        Runnable finish=()->{sync.run();dialog.dismiss();back.run();};
        dialog.setOnCancelListener(d->finish.run());
        dialog.show();dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.88));
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        p.setFocusableInTouchMode(true);p.requestFocus();
        Runnable changed=()->{persist();refresh.run();};
        add.setOnClickListener(v->{sync.run();chooseCandidate(changed,brand,name);});
        clear.setOnClickListener(v->new AlertDialog.Builder(host).setTitle("Clear builder draft?")
            .setMessage("Remove draft buttons and name only. Test Lab and My Remotes are not affected.")
            .setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{draft.keys.clear();draft.model="";draft.manufacturer="";brand.setText("");name.setText("");changed.run();}).show());
        list.setOnItemClickListener((parent,v,pos,id)->{if(pos<draft.keys.size())editKey(pos,changed);});
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->finish.run());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            sync.run();final IrplusCodec.Remote remote;
            try{remote=draft.build(draft.manufacturer,draft.model);}catch(IllegalArgumentException e){toast(e.getMessage());return;}
            int untested=0,failed=0;for(RemoteBuilderDraft.Key k:draft.keys){if(k.result==LabCandidate.FAILS)failed++;else if(k.result!=LabCandidate.WORKS)untested++;}
            new AlertDialog.Builder(host).setTitle("Save new remote?")
                .setMessage(remote.displayName()+" · "+remote.items.size()+" buttons\n"+untested+" untested · "+failed+" marked failed\nA new remote is added; existing remotes and the draft are preserved.")
                .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{sync.run();dialog.dismiss();onSave.accept(remote);}).show();
        });
        TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable e){
            draft.manufacturer=brand.getText().toString();draft.model=name.getText().toString();
            clear.setEnabled(!draft.keys.isEmpty()||!draft.model.isEmpty()||!draft.manufacturer.isEmpty());
        }};
        brand.addTextChangedListener(watcher);name.addTextChangedListener(watcher);
        // Save on focus changes, edits and close. No file writes per keystroke.
        brand.setOnFocusChangeListener((v,focus)->{if(!focus)sync.run();});name.setOnFocusChangeListener((v,focus)->{if(!focus)sync.run();});
        refresh.run();if(initial!=null)chooseButtons(initial,changed,brand,name);
    }
    private void chooseCandidate(Runnable changed,EditText brand,EditText name){
        if(candidates.isEmpty()){toast("Add candidates in Remote Finder first.");return;}
        String[] labels=new String[candidates.size()];
        for(int i=0;i<labels.length;i++){LabCandidate c=candidates.get(i);labels[i]=c.remote.displayName()+" · "+c.count(LabCandidate.WORKS)+" working";}
        new AlertDialog.Builder(host).setTitle("Choose source remote").setItems(labels,(d,i)->chooseButtons(candidates.get(i),changed,brand,name)).setNegativeButton("Cancel",null).show();
    }
    private void chooseButtons(LabCandidate c,Runnable changed,EditText brand,EditText name){
        List<Integer> indices=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(int i=0;i<c.results.length;i++)if(c.testable(i)){indices.add(i);labels.add(c.remote.items.get(i).label+" · "+status(c.results[i]));}
        if(indices.isEmpty()){toast("No supported buttons.");return;}
        boolean[] selected=new boolean[indices.size()];for(int i=0;i<selected.length;i++)selected[i]=c.results[indices.get(i)]==LabCandidate.WORKS;
        AlertDialog pick=new AlertDialog.Builder(host).setTitle(c.remote.displayName()+" — select buttons")
            .setMultiChoiceItems(labels.toArray(new String[0]),selected,(d,i,on)->selected[i]=on)
            .setNeutralButton("Working / all",null).setNegativeButton("Cancel",null).setPositiveButton("Add selected",null).create();
        pick.show();
        pick.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            new AlertDialog.Builder(host).setTitle("Quick selection").setItems(new String[]{"Working only","All except failed","All supported","Clear selection"},(d,which)->{
                for(int i=0;i<selected.length;i++){
                    int r=c.results[indices.get(i)];selected[i]=which==0?r==LabCandidate.WORKS:which==1?r!=LabCandidate.FAILS:which==2;
                    pick.getListView().setItemChecked(i,selected[i]);
                }
            }).setNegativeButton("Cancel",null).show();
        });
        pick.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int count=0,failed=0;for(int i=0;i<selected.length;i++)if(selected[i]){count++;if(c.results[indices.get(i)]==LabCandidate.FAILS)failed++;}
            if(count==0){toast("Select at least one button.");return;}
            Runnable append=()->{
                int added=0,duplicates=0,limited=0;
                for(int i=0;i<selected.length;i++)if(selected[i]){
                    int k=indices.get(i);int r=draft.add(c.remote.items.get(k),c.remote.displayName(),c.results[k]);
                    if(r>0)added++;else if(r==0)duplicates++;else limited++;
                }
                if(added>0&&draft.model.trim().isEmpty()){
                    brand.setText(c.remote.manufacturer);name.setText(c.remote.model+" Custom");
                    draft.manufacturer=brand.getText().toString();draft.model=name.getText().toString();
                }
                pick.dismiss();changed.run();toast(added+" added · "+duplicates+" duplicates skipped"+(limited>0?" · "+limited+" over draft limit":""));
            };
            if(failed>0)new AlertDialog.Builder(host).setTitle("Include failed buttons?").setMessage(failed+" selected buttons were marked failed. Include them anyway?").setNegativeButton("Cancel",null).setPositiveButton("Include",(d,w)->append.run()).show();
            else append.run();
        });
    }
    private void editKey(int index,Runnable changed){
        RemoteBuilderDraft.Key key=draft.keys.get(index);
        new AlertDialog.Builder(host).setTitle(key.label)
            .setItems(new String[]{"Send IR","Rename","Move earlier","Move later","Remove button"},(d,which)->{
                if(which==0)test.accept(key.pronto);
                else if(which==1){
                    EditText input=new EditText(host);input.setSingleLine(true);input.setText(key.label);input.selectAll();input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
                    AlertDialog rename=new AlertDialog.Builder(host).setTitle("Button label").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Rename",null).create();rename.show();
                    rename.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(draft.rename(index,input.getText().toString())){rename.dismiss();changed.run();}else toast("Choose a nonempty, unique label.");});
                }else if(which==2||which==3){if(draft.move(index,which==2?-1:1))changed.run();}
                else{draft.keys.remove(index);changed.run();}
            }).setNegativeButton("Cancel",null).show();
    }
}
