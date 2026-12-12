package com.mixtervee.irstudio;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
public class IrSignalIndexTest {
    private IrplusCodec.Item item(String label,String code){return new IrplusCodec.Item(label,code,4,false);}
    @Test public void identicalSignalsIgnoreLabelsAndFormatting(){
        IrSignalIndex ix=new IrSignalIndex(Arrays.asList(item("Left","0000 006D 0001 0000 0015 0020"),item("Other","0000 006d 0001 0000 0015 0020"),item("Left","0000 006D 0001 0000 0015 0021")));
        assertEquals(3,ix.valid);assertEquals(2,ix.groups.size());assertEquals(2,ix.groups.values().iterator().next().size());
    }
    @Test public void carrierAndTimingMatter(){
        IrSignalIndex.Key a=new IrSignalIndex.Key(IrplusCodec.decodePronto("0000 006D 0001 0000 0015 0020"));
        IrSignalIndex.Key b=new IrSignalIndex.Key(IrplusCodec.decodePronto("0000 006E 0001 0000 0015 0020"));
        IrSignalIndex.Key c=new IrSignalIndex.Key(IrplusCodec.decodePronto("0000 006D 0001 0000 0015 0021"));
        assertNotEquals(a,b);assertNotEquals(a,c);assertNotEquals(a.fingerprint(),b.fingerprint());assertEquals(14,a.fingerprint().length());
    }
    @Test public void skipsSpacesMissingAndInvalid(){
        IrSignalIndex ix=new IrSignalIndex(Arrays.asList(item("empty",""),item("bad","oops"),new IrplusCodec.Item("","",1,true)));
        assertEquals(1,ix.missing);assertEquals(1,ix.invalid);assertEquals(0,ix.valid);assertTrue(ix.groups.isEmpty());
    }
}
