package com.mixtervee.irstudio;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.assertEquals;

public class RemoteStartupTest {
    private IrplusCodec.Remote remote(String model, boolean learned) {
        IrplusCodec.Remote remote = new IrplusCodec.Remote("Test", model);
        remote.items.add(new IrplusCodec.Item("Power",
            learned ? "0000 006D 0001 0000 0010 0020" : "", 6, false));
        return remote;
    }

    @Test public void emptyLibraryOpensWorkshop() {
        assertEquals(-1, RemoteStartup.select(Collections.emptyList(), -1, null, null));
    }
    @Test public void unlearnedLibraryOpensWorkshop() {
        assertEquals(-1, RemoteStartup.select(Arrays.asList(remote("A", false)), 0, "Test", "A"));
    }
    @Test public void firstPlayableWhenNoPreviousRemote() {
        assertEquals(1, RemoteStartup.select(Arrays.asList(remote("A", false), remote("B", true)), -1, null, null));
    }
    @Test public void reopensLastUsedRemote() {
        assertEquals(1, RemoteStartup.select(Arrays.asList(remote("A", true), remote("B", true)), 1, "Test", "B"));
    }
    @Test public void findsRemoteAfterReordering() {
        assertEquals(0, RemoteStartup.select(Arrays.asList(remote("B", true), remote("A", true)), 1, "Test", "B"));
    }
    @Test public void fallsBackWhenLastRemoteRemoved() {
        assertEquals(0, RemoteStartup.select(Arrays.asList(remote("A", true)), 1, "Test", "B"));
    }
}
