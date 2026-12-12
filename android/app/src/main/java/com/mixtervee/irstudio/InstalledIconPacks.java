package com.mixtervee.irstudio;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.LinkedHashMap;
import java.util.Map;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.util.LruCache;
import android.util.Xml;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.TreeSet;
import java.util.List;

/** Discover compatible locally installed icon packs and read their public drawable catalogs.
 * No APK extraction, redistribution, network access or licensing bypass.
 */
final class InstalledIconPacks {
    // Legacy visibility declarations keep existing assignments working even if
    // a paid pack does not advertise one of the common launcher intents.
    private static final String[] LEGACY = {"com.jndapp.lux.iconpack", "com.jndapp.line.x.iconpack"};
    private static final String[] ACTIONS = {"org.adw.launcher.THEMES", "org.adw.ActivityStarter.THEMES", "org.adw.launcher.icons.ACTION_PICK_ICON", "com.novalauncher.THEME", "com.teslacoilsw.launcher.THEME", "com.anddoes.launcher.THEME", "com.gau.go.launcherex.theme", "com.fede.launcher.THEME_ICONPACK", "com.dlto.atom.launcher.THEME", "com.sonymobile.home.ICON_PACK", "ch.deletescape.lawnchair.ICONPACK", "net.oneplus.launcher.icons.ICONPACK"};
    private final Map<String,String> discovered = new LinkedHashMap<>();
    private boolean discoveryComplete;
    private final Context context;
    private final HashMap<String,List<String>> catalogs = new HashMap<>();
    private final LruCache<String,String> images = new LruCache<String,String>(2_000_000) {
        @Override protected int sizeOf(String key, String value) { return value.length(); }
    };
    InstalledIconPacks(Context context) { this.context = context.getApplicationContext(); }

    private void addPack(PackageManager pm,String pkg) {
        if(pkg==null||pkg.equals(context.getPackageName())||discovered.containsKey(pkg))return;
        try {
            android.content.pm.ApplicationInfo info=pm.getApplicationInfo(pkg,0);
            if(!info.enabled)return;
            Resources r=pm.getResourcesForApplication(info);
            boolean catalog=false;
            for(String file:new String[]{"drawable","appfilter"}) {
                if(r.getIdentifier(file,"xml",pkg)!=0){catalog=true;break;}
                try(InputStream in=r.getAssets().open(file+".xml")){catalog=true;break;}catch(Exception ignored){}
            }
            if(catalog)discovered.put(pkg,pm.getApplicationLabel(info).toString());
        }catch(Exception ignored){}
    }
    private void discover(boolean refresh) {
        if(discoveryComplete&&!refresh)return;
        discovered.clear();catalogs.clear();images.evictAll();
        PackageManager pm=context.getPackageManager();
        for(String pkg:LEGACY)addPack(pm,pkg);
        for(String action:ACTIONS){
            try {
                for(ResolveInfo info:pm.queryIntentActivities(new Intent(action),0))
                    if(info.activityInfo!=null)addPack(pm,info.activityInfo.packageName);
                Intent category=new Intent(Intent.ACTION_MAIN).addCategory(action);
                for(ResolveInfo info:pm.queryIntentActivities(category,0))
                    if(info.activityInfo!=null)addPack(pm,info.activityInfo.packageName);
            }catch(Exception ignored){}
        }
        discoveryComplete=true;
    }
    private boolean allowed(String pkg) {
        discover(false);
        return discovered.containsKey(pkg);
    }
    private Resources resources(String pkg) throws Exception {
        if (!allowed(pkg)) throw new IllegalArgumentException("Unavailable or incompatible icon pack");
        return context.getPackageManager().getResourcesForApplication(pkg);
    }
    synchronized String packs() {
        discover(true);
        JSONArray result=new JSONArray();
        List<Map.Entry<String,String>> entries=new ArrayList<>(discovered.entrySet());
        entries.sort((a,b)->a.getValue().compareToIgnoreCase(b.getValue()));
        for(Map.Entry<String,String> e:entries)try{
            JSONObject row=new JSONObject();row.put("id",e.getKey());row.put("name",e.getValue());result.put(row);
        }catch(Exception ignored){}
        return result.toString();
    }

    private void readNames(XmlPullParser p, TreeSet<String> out) throws Exception {
        int event = p.getEventType();
        while(event != XmlPullParser.END_DOCUMENT && out.size()<30000) {
            if(event==XmlPullParser.START_TAG && "item".equals(p.getName())) {
                String name=p.getAttributeValue(null,"drawable");
                if(name==null)name=p.getAttributeValue(null,"name");
                if(name!=null){
                    if(name.startsWith("@drawable/"))name=name.substring(10);
                    if(name.matches("[a-zA-Z0-9_]{1,200}"))out.add(name);
                }
            }
            event=p.next();
        }
    }

    private List<String> catalog(String pkg) throws Exception {
        List<String> cached=catalogs.get(pkg);if(cached!=null)return cached;
        Resources r=resources(pkg);TreeSet<String> names=new TreeSet<>();
        for(String file:new String[]{"drawable","appfilter"}) {
            int id=r.getIdentifier(file,"xml",pkg);
            if(id!=0)try(XmlResourceParser p=r.getXml(id)){readNames(p,names);}catch(Exception ignored){}
            try(InputStream input=r.getAssets().open(file+".xml")){
                XmlPullParser p=Xml.newPullParser();p.setInput(input,"UTF-8");readNames(p,names);
            }catch(Exception ignored){}
        }
        List<String> verified=new ArrayList<>();
        for(String name:names)if(r.getIdentifier(name,"drawable",pkg)!=0)verified.add(name);
        if(verified.isEmpty())throw new IllegalArgumentException("No compatible public drawable catalog found");
        catalogs.put(pkg,verified);return verified;
    }
    synchronized String page(String pkg,String query,int offset) {
        JSONObject result=new JSONObject();
        try {
            String q=query==null?"":query.trim().toLowerCase(Locale.ROOT);
            if(q.length()>100)q=q.substring(0,100);
            List<String> filtered=new ArrayList<>();
            for(String n:catalog(pkg))if(n.toLowerCase(Locale.ROOT).contains(q.replace(' ','_'))||n.toLowerCase(Locale.ROOT).contains(q))filtered.add(n);
            int start=Math.max(0,Math.min(offset,Math.max(0,filtered.size()-1)));
            JSONArray rows=new JSONArray();
            for(int i=start;i<Math.min(start+24,filtered.size());i++)rows.put(filtered.get(i));
            result.put("total",filtered.size());result.put("offset",start);result.put("names",rows);
        }catch(Exception e){try{result.put("error",e.getMessage());}catch(Exception ignored){}}
        return result.toString();
    }
    synchronized String image(String reference) {
        if(reference==null||reference.length()>480)return "";
        String[] pair=reference.split(":",-1);
        if(pair.length!=2||!allowed(pair[0])||!pair[1].matches("[a-zA-Z0-9_]{1,200}"))return "";
        String cached=images.get(reference);if(cached!=null)return cached;
        Bitmap bitmap=null;
        try {
            Resources r=resources(pair[0]);
            int id=r.getIdentifier(pair[1],"drawable",pair[0]);if(id==0)return "";
            Drawable d=r.getDrawable(id,null).mutate();
            bitmap=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
            int iw=Math.max(1,d.getIntrinsicWidth()),ih=Math.max(1,d.getIntrinsicHeight());
            float scale=128f/Math.max(iw,ih);
            int w=Math.max(1,Math.round(iw*scale)),h=Math.max(1,Math.round(ih*scale));
            d.setBounds((128-w)/2,(128-h)/2,(128-w)/2+w,(128-h)/2+h);
            d.draw(new Canvas(bitmap));
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
            String uri="data:image/png;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
            images.put(reference,uri);return uri;
        }catch(Exception e){return "";}finally{if(bitmap!=null)bitmap.recycle();}
    }
}
