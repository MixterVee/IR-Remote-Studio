package com.mixtervee.irstudio;
import java.io.ByteArrayOutputStream;
import java.util.*;
/** Experimental D552 WAVZip transmission, based on independently documented
 * deadboy18/Ocrustar-USB-IR and ariemeir's 045C:0132 protocol analysis.
 * No firmware writes. See docs/OCRUSTAR-V077-TRANSMISSION.md.
 */
final class OcrustarTransmitCodec {
    private OcrustarTransmitCodec(){}
    private static final class Pair {
        final int mark,space;
        Pair(int m,int s){mark=m;space=s;}
        @Override public boolean equals(Object o){return o instanceof Pair && ((Pair)o).mark==mark && ((Pair)o).space==space;}
        @Override public int hashCode(){return 31*mark+space;}
        long total(){return (long)mark+space;}
    }
    static int mangle(int b){return (~(Integer.reverse(b&255)>>>24))&255;}
    // Current reference driver uses raw microseconds above 2032; earlier
    // documentation incorrectly prescaled long pulses as well.
    static void timing(ByteArrayOutputStream out,int us){
        if(us<24||us>1900000)throw new IllegalArgumentException("USB timing outside supported range: "+us+" us");
        if(us<=2032){out.write((us+8)/16);return;}
        int v=us;
        do{int b=v&127;v>>>=7;if(v!=0)b|=128;out.write(b==255?254:b);}while(v!=0);
    }
    static byte[] payload(int[] timings){
        if(timings==null||timings.length<2||timings.length>10000||(timings.length&1)!=0)throw new IllegalArgumentException("Invalid mark/space pairs");
        List<Pair> pairs=new ArrayList<>();Map<Pair,Integer> counts=new LinkedHashMap<>();long sum=0;
        for(int i=0;i<timings.length;i+=2){
            int m=timings[i],s=timings[i+1];
            if(m<24||s<24||m>1900000||s>1900000)throw new IllegalArgumentException("Unsupported USB pulse/space duration");
            sum+=(long)m+s;if(sum>=2000000)throw new IllegalArgumentException("IR signal exceeds two seconds");
            Pair p=new Pair(m,s);pairs.add(p);counts.put(p,counts.getOrDefault(p,0)+1);
        }
        List<Pair> ranked=new ArrayList<>(counts.keySet());
        ranked.sort((a,b)->Integer.compare(counts.get(b),counts.get(a)));
        Pair a=ranked.get(0),b=ranked.size()>1?ranked.get(1):a;
        Pair shortPair=a.total()<=b.total()?a:b,longPair=a.total()<=b.total()?b:a;
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        timing(out,longPair.mark);timing(out,longPair.space);timing(out,shortPair.mark);timing(out,shortPair.space);
        out.write(255);out.write(255);out.write(255);
        for(Pair p:pairs){if(p.equals(shortPair))out.write(0);else if(p.equals(longPair))out.write(1);else{timing(out,p.mark);timing(out,p.space);}}
        return out.toByteArray();
    }
    static List<byte[]> frames(int carrier,int[] timings){
        if(carrier<10000||carrier>100000)throw new IllegalArgumentException("Unsupported carrier");
        byte[] payload=payload(timings);if(payload.length>65535)throw new IllegalArgumentException("USB payload too large");
        ByteArrayOutputStream message=new ByteArrayOutputStream();
        for(int i=0;i<4;i++)message.write(255);
        int f=carrier+0x7ffff;message.write(mangle(f>>>8));message.write(mangle(f>>>16));message.write(mangle(f));
        message.write(mangle(payload.length>>>8));message.write(mangle(payload.length));message.write(payload,0,payload.length);
        byte[] all=message.toByteArray();List<byte[]> result=new ArrayList<>();
        for(int offset=0;offset<all.length;offset+=62){
            int n=Math.min(62,all.length-offset);byte[] frame=new byte[n+(n==62?1:0)];System.arraycopy(all,offset,frame,0,n);
            if(n==62){int sum=0;for(int i=0;i<62;i++)sum+=frame[i]&255;frame[62]=(byte)mangle((sum&240)|((sum>>>8)&15));}
            result.add(frame);
        }
        return result;
    }
}
