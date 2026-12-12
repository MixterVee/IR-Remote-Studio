package com.mixtervee.irstudio;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.assertEquals;
public class BatchRemoteImportTest {
    private IrplusCodec.Remote remote(String model, String label) {
        IrplusCodec.Remote r = new IrplusCodec.Remote("Test", model);
        r.items.add(new IrplusCodec.Item(label, "0000 006D 0001 0000 0010 0020", 6, false));
        return r;
    }
    @Test public void skipsExistingAndWithinBatchDuplicates() {
        BatchRemoteImport b = new BatchRemoteImport(Arrays.asList(remote("A", "Power")));
        b.add(Arrays.asList(remote("A", "Power"), remote("B", "Power"), remote("B", "Power")));
        assertEquals(1, b.added.size()); assertEquals(2, b.duplicates);
    }
    @Test public void sameNameDifferentCommandPreserved() {
        BatchRemoteImport b = new BatchRemoteImport(Collections.singletonList(remote("A", "Power")));
        b.add(Collections.singletonList(remote("A", "Mute")));
        assertEquals(1, b.added.size());
    }
    @Test public void respectsLibraryLimit() {
        BatchRemoteImport b = new BatchRemoteImport(Collections.nCopies(100, remote("A", "Power")));
        b.add(Collections.singletonList(remote("B", "Power")));
        assertEquals(0, b.added.size()); assertEquals(1, b.overLimit);
    }
}
