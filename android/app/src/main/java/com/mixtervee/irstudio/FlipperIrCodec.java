package com.mixtervee.irstudio;
import java.util.*;
/** Flipper IR signals v1: raw, NEC family, Samsung32, Sony SIRC, Pioneer and Kaseikyo. */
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
            // Sony and Pioneer require minimum frame counts, not simply
            // a single copy of the waveform. Leave toggle-dependent protocols
            // unlearned until their per-press state is supported.
            if("SIRC".equals(protocol)||"SIRC15".equals(protocol)||"SIRC20".equals(protocol)){
                int width="SIRC".equals(protocol)?12:"SIRC15".equals(protocol)?15:20;
                if(a>=(1L<<(width-7))||c>127)throw new IllegalArgumentException("SIRC width");
                return WinLircCodec.encode(40000,sony(a,c,width));
            }
            if("Pioneer".equals(protocol)){
                if(a>255||c>255)throw new IllegalArgumentException("Pioneer width");
                long value=a|((a^255)<<8)|(c<<16)|((c^255)<<24);
                for(int repeat=0;repeat<2;repeat++)
                    distance(times,value,32,8500,4225,500,500,1500,26000);
                return WinLircCodec.encode(40000,times);
            }
            if("Kaseikyo".equals(protocol)){
                if(a>0x3ffffffL||c>1023)throw new IllegalArgumentException("Kaseikyo width");
                return WinLircCodec.encode(38000,kaseikyo(a,c));
            }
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
    /** LSB-first pulse-distance frame, including final mark and trailing space. */
    private static void distance(List<Integer> t,long bits,int count,int hm,int hs,
                                 int mark,int zero,int one,int gap){
        t.add(hm);t.add(hs);
        for(int i=0;i<count;i++){t.add(mark);t.add(((bits>>>i)&1)!=0?one:zero);}
        t.add(mark);t.add(gap);
    }
    private static List<Integer> sony(long address,long command,int width){
        long bits=(address<<7)|command;
        List<Integer> t=new ArrayList<>();
        for(int frame=0;frame<3;frame++){
            int elapsed=3000;t.add(2400);t.add(600);
            for(int i=0;i<width;i++){
                int mark=((bits>>>i)&1)!=0?1200:600;
                t.add(mark);elapsed+=mark;
                int gap=i==width-1?45000-elapsed:600;
                t.add(gap);elapsed+=gap;
            }
        }
        return t;
    }
    private static List<Integer> kaseikyo(long address,long command){
        // Flipper's packed address fields: two-bit ID, vendor, two genres.
        int vendor=(int)(address>>>8)&0xffff;
        int lo=vendor&255,hi=vendor>>>8;
        int parity=lo^hi;parity=(parity&15)^(parity>>>4);
        int b2=parity|((int)((address>>>4)&15)<<4);
        int b3=(int)(address&15)|((int)(command&15)<<4);
        int b4=((int)((address>>>24)&3)<<6)|(int)(command>>>4);
        int b5=b2^b3^b4;
        long packed=(long)lo|((long)hi<<8)|((long)b2<<16)|((long)b3<<24)|((long)b4<<32)|((long)b5<<40);
        List<Integer> t=new ArrayList<>();
        distance(t,packed,48,3456,1728,432,432,1296,74000);
        return t;
    }
    private static String required(Map<String,String> f,String key){String v=f.get(key);if(v==null||v.isEmpty())throw new IllegalArgumentException("Missing "+key);return v;}
    private static long hex(String raw){
        String[] tokens=raw.trim().split("\\s+");if(tokens.length!=4)throw new IllegalArgumentException("Expected 4 bytes");
        long value=0;for(int i=0;i<4;i++){if(!tokens[i].matches("[0-9a-fA-F]{2}"))throw new IllegalArgumentException("Hex");value|=(long)Integer.parseInt(tokens[i],16)<<(i*8);}return value;
    }
}
