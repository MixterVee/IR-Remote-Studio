package com.mixtervee.irstudio;
import java.util.*;
/** Flipper IR signals v1: raw and single-frame NEC family / Samsung32. */
final class FlipperIrCodec {
    static IrplusCodec.Remote read(String body,String brand,String model){
        if(body.length()>2_000_000)throw new IllegalArgumentException("Remote too large");
        Map<String,String> fields=new LinkedHashMap<>();
        IrplusCodec.Remote remote=new IrplusCodec.Remote(brand,model);
        boolean header=false,version=false;
        for(String line:body.split("\\r?\\n")){
            line=line.trim();if(line.isEmpty()||line.startsWith("#"))continue;
            int colon=line.indexOf(':');if(colon<0)continue;
            String key=line.substring(0,colon).trim(),value=line.substring(colon+1).trim();
            if(key.equals("Filetype")){header=value.equals("IR signals file");continue;}
            if(key.equals("Version")){version=value.equals("1");continue;}
            if(key.equals("name")&&fields.containsKey("name")){append(remote,fields);fields.clear();}
            fields.put(key,value);
        }
        if(!header||!version)throw new IllegalArgumentException("Not a supported Flipper remote file");
        if(fields.containsKey("name"))append(remote,fields);
        if(remote.items.isEmpty())throw new IllegalArgumentException("No buttons found");
        return remote;
    }
    private static void append(IrplusCodec.Remote remote,Map<String,String> f){
        if(remote.items.size()>=500)throw new IllegalArgumentException("Too many buttons");
        String name=f.get("name");
        if(name==null||name.isEmpty())name="Button "+(remote.items.size()+1);
        name=name.replaceAll("[\\p{Cntrl}]"," ");
        if(name.length()>100)name=name.substring(0,100);
        String pronto="";
        try{pronto=convert(f);}catch(IllegalArgumentException ignored){}
        remote.items.add(new IrplusCodec.Item(name,pronto,4,false));
    }
    static String convert(Map<String,String> f){
        List<Integer> times=new ArrayList<>();int hz=38000;
        String type=f.get("type");
        if("raw".equals(type)){
            hz=Integer.parseInt(required(f,"frequency"));
            if(hz<10000||hz>100000)throw new IllegalArgumentException("Carrier");
            String[] tokens=required(f,"data").split("\\s+");
            if(tokens.length<1||tokens.length>1024)throw new IllegalArgumentException("Timing count");
            for(String token:tokens){int n=Integer.parseInt(token);if(n<=0)throw new IllegalArgumentException("Timing");times.add(n);}
            if(times.size()%2!=0)times.add(10000);
        }else if("parsed".equals(type)){
            String protocol=required(f,"protocol");
            long a=hex(required(f,"address")),c=hex(required(f,"command"));
            long bits;int count=32,header=9000,mark=560,space=1690;
            switch(protocol){
                case "NEC": if(a>255||c>255)throw new IllegalArgumentException("NEC width");bits=a|((a^255)<<8)|(c<<16)|((c^255)<<24);break;
                case "NECext":if(a>65535||c>65535)throw new IllegalArgumentException("NECext width");bits=a|(c<<16);break;
                case "NEC42":if(a>8191||c>255)throw new IllegalArgumentException("NEC42 width");bits=a|((a^8191)<<13)|(c<<26)|((c^255)<<34);count=42;break;
                case "NEC42ext":if(a>0x3ffffffL||c>65535)throw new IllegalArgumentException("NEC42ext width");bits=a|(c<<26);count=42;break;
                case "Samsung32":if(a>255||c>255)throw new IllegalArgumentException("Samsung width");header=4500;bits=a|(a<<8)|(c<<16)|((c^255)<<24);break;
                default:throw new IllegalArgumentException("Unsupported protocol");
            }
            times.add(header);times.add(4500);
            for(int i=0;i<count;i++){times.add(mark);times.add(((bits>>>i)&1)==1?space:560);}
            times.add(mark);times.add(40000);
        }else throw new IllegalArgumentException("Unsupported signal type");
        return WinLircCodec.encode(hz,times);
    }
    private static String required(Map<String,String> f,String key){String v=f.get(key);if(v==null||v.isEmpty())throw new IllegalArgumentException("Missing "+key);return v;}
    private static long hex(String raw){
        String[] tokens=raw.trim().split("\\s+");if(tokens.length!=4)throw new IllegalArgumentException("Expected 4 bytes");
        long value=0;for(int i=0;i<4;i++){if(!tokens[i].matches("[0-9a-fA-F]{2}"))throw new IllegalArgumentException("Hex");value|=(long)Integer.parseInt(tokens[i],16)<<(i*8);}return value;
    }
}
