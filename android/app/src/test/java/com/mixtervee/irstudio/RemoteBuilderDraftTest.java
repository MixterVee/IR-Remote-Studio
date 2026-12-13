package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
public class RemoteBuilderDraftTest {
    private static final String HEADER="Filetype: IR signals file\nVersion: 1\n";
    private static LabCandidate candidate(String path,String label,String code){
        return new LabCandidate(new RemoteDatabase.Entry(path,true),HEADER+"name: "+label+"\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: "+code+" 00 00 00\n");
    }
    @Test public void mergeDeduplicateAndPreserveDifferentCodes(){
        LabCandidate a=candidate("TVs/TCL/A.ir","Power","09");
        LabCandidate b=candidate("TVs/TCL/B.ir","Power","10");
        RemoteBuilderDraft draft=new RemoteBuilderDraft();
        assertEquals(1,draft.add(a.remote.items.get(0),"A",1));
        assertEquals(0,draft.add(a.remote.items.get(0),"B",1));
        assertEquals(1,draft.add(b.remote.items.get(0),"B",0));
        assertEquals("Power (2)",draft.keys.get(1).label);
        assertEquals(0,draft.add(b.remote.items.get(0),"B",0));
        assertTrue(draft.rename(1,"Alternate Power"));assertTrue(draft.move(1,-1));
        IrplusCodec.Remote saved=draft.build("TCL","Custom");
        assertEquals("Alternate Power",saved.items.get(0).label);
        assertEquals(b.remote.items.get(0).prontoHex,saved.items.get(0).prontoHex);
        assertEquals("Power",b.remote.items.get(0).label);
        assertEquals(0,b.results[0]);
        saved.items.clear();assertEquals(2,draft.keys.size());
    }
    @Test public void invalidOrUnsupportedExcluded(){
        RemoteBuilderDraft d=new RemoteBuilderDraft();
        assertEquals(0,d.add(new IrplusCodec.Item("Unsupported","",4,false),"A",0));
        try{d.build("","Empty");fail("must reject empty");}catch(IllegalArgumentException expected){}
    }
}
