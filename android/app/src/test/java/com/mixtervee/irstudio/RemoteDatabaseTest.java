package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
public class RemoteDatabaseTest {
    @Test public void confirmedAliasAndSeparateSource() throws Exception {
        String p="TVs/Hisense/Hisense_RokuTV.ir";
        List<RemoteDatabase.Entry> e=RemoteDatabase.index(new ByteArrayInputStream(p.getBytes(StandardCharsets.UTF_8)),true);
        assertEquals(1,e.size());assertTrue(e.get(0).confirmed);
        assertTrue(e.get(0).searchText().contains("65r6107"));
        assertEquals("TV",e.get(0).category);
        assertTrue(e.get(0).base().contains("Lucaslhm/Flipper-IRDB"));
    }
    @Test public void officialStillResolves() throws Exception {
        RemoteDatabase.Entry e=new RemoteDatabase.Entry("database/categories/TV/Hisense/Hisense_X/Hisense_X.ir");
        assertFalse(e.confirmed);assertEquals("Hisense X",e.title());
        assertTrue(e.base().contains("flipperdevices/IRDB"));
    }
    @Test public void cascadingFiltersAndAliasModel(){
        RemoteDatabase.Entry a=new RemoteDatabase.Entry("TVs/Hisense/Hisense_RokuTV.ir",true);
        RemoteDatabase.Entry b=new RemoteDatabase.Entry("TVs/HISENSE/Hisense_58R5.ir",true);
        RemoteDatabase.Entry c=new RemoteDatabase.Entry("TVs/Sony/Sony_X90.ir",true);
        RemoteDatabase.Entry d=new RemoteDatabase.Entry("ACs/Hisense/Hisense_AC.ir",true);
        List<RemoteDatabase.Entry> all=java.util.Arrays.asList(a,b,c,d);
        assertEquals(3,RemoteDatabase.manufacturerOptions(all,"TV").size());
        List<String> models=RemoteDatabase.modelOptions(all,"TV","Hisense");
        assertEquals(3,models.size());assertTrue(models.contains("65R6107 — Roku TV (tested)"));
        RemoteDatabase.FinderState state=new RemoteDatabase.FinderState();
        state.category="TV";state.brand="Hisense";state.model="65R6107 — Roku TV (tested)";
        assertTrue(RemoteDatabase.matches(a,state));assertFalse(RemoteDatabase.matches(b,state));assertFalse(RemoteDatabase.matches(c,state));assertFalse(RemoteDatabase.matches(d,state));
        state.query="65R-6107";assertTrue(RemoteDatabase.matches(a,state));
        state.query="HU-RCRUS-21G";assertTrue(RemoteDatabase.matches(a,state));
        state.query="nonexistent";assertFalse(RemoteDatabase.matches(a,state));
    }
    @Test public void compiledQueryAndResultLimit(){
        java.util.List<RemoteDatabase.Entry> entries=new java.util.ArrayList<>();
        for(int i=0;i<500;i++)entries.add(new RemoteDatabase.Entry("TVs/TCL/TCL_Model-"+i+".ir",true));
        entries.add(new RemoteDatabase.Entry("TVs/Hisense/Hisense_RokuTV.ir",true));
        RemoteDatabase.SearchResult r=RemoteDatabase.search(entries,RemoteDatabase.ALL_TYPES,RemoteDatabase.ALL_BRANDS,RemoteDatabase.ALL_MODELS,"TCL");
        assertEquals(500,r.count);assertEquals(250,r.visible.size());
        r=RemoteDatabase.search(entries,"TV","TCL",RemoteDatabase.ALL_MODELS,"model-499");
        assertEquals(1,r.count);assertEquals("Model-499",r.visible.get(0).model);
        r=RemoteDatabase.search(entries,"TV","Hisense",RemoteDatabase.ALL_MODELS,"65R-6107");
        assertEquals(1,r.count);assertTrue(r.visible.get(0).confirmed);
        r=RemoteDatabase.search(entries,"TV","TCL",RemoteDatabase.ALL_MODELS,"no such model");
        assertEquals(0,r.count);
    }
}
