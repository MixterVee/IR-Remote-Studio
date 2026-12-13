package com.mixtervee.irstudio;
import java.util.*;

/** Independent draft; all waveform data is copied, never edited in its source. */
final class RemoteBuilderDraft {
    static final int MAX=100, MAX_BYTES=1_000_000;
    static final class Key {
        final String label,pronto,source;
        final int span,result;
        Key(String label,String pronto,int span,String source,int result){
            this.label=label;this.pronto=pronto;this.span=span;this.source=source;this.result=result;
        }
        Key rename(String label){return new Key(label,pronto,span,source,result);}
    }
    final List<Key> keys=new ArrayList<>();
    String manufacturer="",model="";
    static String normalize(String s){return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
    static String signal(String s){return s.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+"," ");}
    boolean labelExists(String label,int except){
        for(int i=0;i<keys.size();i++)if(i!=except&&normalize(keys.get(i).label).equals(normalize(label)))return true;
        return false;
    }
    int bytes(){int total=0;for(Key k:keys)total+=k.pronto.length()+k.label.length()+k.source.length();return total;}
    /** Exact label/code duplicates skipped; distinct same-name codes remain explicit alternatives. */
    int add(IrplusCodec.Item item,String source,int result){
        if(item.space||item.prontoHex.isEmpty())return 0;
        String label=item.label.trim();if(label.isEmpty())label="Button";
        if(label.length()>80)label=label.substring(0,80);
        String normalized=normalize(label),wave=signal(item.prontoHex);
        for(Key k:keys)if(signal(k.pronto).equals(wave)&&(normalize(k.label).equals(normalized)||normalize(k.label).matches(java.util.regex.Pattern.quote(normalized)+" \\(\\d+\\)")))return 0;
        if(keys.size()>=MAX||bytes()+wave.length()+label.length()+source.length()+12>MAX_BYTES)return -1;
        IrplusCodec.decodePronto(wave);
        String stem=label;
        for(int i=2;labelExists(label,-1);i++)label=stem+" ("+i+")";
        keys.add(new Key(label,wave,item.span,source,result));return 1;
    }
    boolean move(int at,int offset){int to=at+offset;if(at<0||at>=keys.size()||to<0||to>=keys.size())return false;Collections.swap(keys,at,to);return true;}
    boolean rename(int at,String name){name=name.trim();if(at<0||at>=keys.size()||name.isEmpty()||name.length()>100||labelExists(name,at))return false;keys.set(at,keys.get(at).rename(name));return true;}
    IrplusCodec.Remote build(String brand,String name){
        brand=brand.trim();name=name.trim();
        if(name.isEmpty()||name.length()>100||brand.length()>100||keys.isEmpty())throw new IllegalArgumentException("Name the remote and add at least one button.");
        IrplusCodec.Remote remote=new IrplusCodec.Remote(brand,name);
        for(Key k:keys)remote.items.add(new IrplusCodec.Item(k.label,k.pronto,k.span,false));
        return remote;
    }
}
