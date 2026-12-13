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
}