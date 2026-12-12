package com.mixtervee.irstudio;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Compare actual carrier and timing arrays, never labels or hash alone. */
final class IrSignalIndex {
    static final class Key {
        final int carrier;
        final int[] timings;
        Key(IrplusCodec.Signal signal) {
            carrier=signal.carrierHz; timings=signal.microseconds.clone();
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k=(Key)o;
            return carrier==k.carrier && Arrays.equals(timings,k.timings);
        }
        @Override public int hashCode() { return 31*carrier+Arrays.hashCode(timings); }
        String fingerprint() {
            try {
                MessageDigest d=MessageDigest.getInstance("SHA-256");
                putInt(d,carrier); putInt(d,timings.length);
                for(int t:timings)putInt(d,t);
                byte[] hash=d.digest();
                StringBuilder out=new StringBuilder();
                for(int i=0;i<6;i++){
                    if(i==2||i==4)out.append('-');
                    out.append(String.format(Locale.ROOT,"%02X",hash[i]&255));
                }
                return out.toString();
            }catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
        }
        private static void putInt(MessageDigest d,int v) {
            d.update((byte)(v>>>24));d.update((byte)(v>>>16));d.update((byte)(v>>>8));d.update((byte)v);
        }
    }
    final Map<Key,List<Integer>> groups=new LinkedHashMap<>();
    int valid,missing,invalid;
    IrSignalIndex(List<IrplusCodec.Item> items) {
        for(int i=0;i<items.size();i++){
            IrplusCodec.Item item=items.get(i);
            if(item.space)continue;
            if(item.prontoHex.isEmpty()){missing++;continue;}
            try {
                Key k=new Key(IrplusCodec.decodePronto(item.prontoHex));
                groups.computeIfAbsent(k,ignored->new ArrayList<>()).add(i);valid++;
            }catch(IllegalArgumentException e){invalid++;}
        }
    }
}
