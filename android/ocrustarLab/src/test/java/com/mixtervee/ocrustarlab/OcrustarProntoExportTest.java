package com.mixtervee.ocrustarlab;

import org.junit.Test;
import static org.junit.Assert.*;

public final class OcrustarProntoExportTest {
    private static int[] repeatedTclStyle() {
        int[] values = new int[72];
        values[0] = 9000; values[1] = 4500;
        for (int i = 2; i < 66; i += 2) {
            values[i] = 560; values[i + 1] = 560;
        }
        values[66] = 560; values[67] = 42000;
        values[68] = 9000; values[69] = 2250;
        values[70] = 560; values[71] = 40000;
        return values;
    }

    @Test public void stripsLaterFramesButKeepsFirstFrameGap() {
        OcrustarProntoExport.Result r = OcrustarProntoExport.prepare(repeatedTclStyle());
        assertEquals(36, r.originalPairs);
        assertEquals(34, r.pairs);
        assertTrue(r.removedRepeat);
        assertTrue(r.pronto.startsWith("0000 006D 0022 0000 "));
        assertEquals(4 + 2 * 34, r.pronto.trim().split("\\s+").length);
    }

    @Test public void doesNotTrimSingleFrame() {
        int[] timings = new int[24];
        for (int i = 0; i < timings.length; i += 2) {
            timings[i] = 560;
            timings[i + 1] = 560;
        }
        OcrustarProntoExport.Result r = OcrustarProntoExport.prepare(timings);
        assertEquals(12, r.pairs);
        assertFalse(r.removedRepeat);
        assertEquals(24 * 560L, r.durationUs);
    }

    @Test public void shortHeaderGapDoesNotClipFrame() {
        int[] timings = new int[32];
        for (int i = 0; i < timings.length; i += 2) {
            timings[i] = 560;
            timings[i + 1] = i == 13 ? 45000 : 560;
        }
        timings[13] = 45000;
        OcrustarProntoExport.Result r = OcrustarProntoExport.prepare(timings);
        assertEquals(16, r.pairs);
        assertFalse(r.removedRepeat);
    }

    @Test public void escapedXmlAndExpectedFormat() {
        OcrustarProntoExport.Result r = OcrustarProntoExport.prepare(repeatedTclStyle());
        String xml = OcrustarProntoExport.toIrplus(r, "TCL & Sons", "TV <A>",
                "Volume \"Up\"");
        assertTrue(xml.contains("manufacturer=\"TCL &amp; Sons\""));
        assertTrue(xml.contains("model=\"TV &lt;A&gt;\""));
        assertTrue(xml.contains("label=\"Volume &quot;Up&quot;\""));
        assertTrue(xml.contains("format=\"PRONTO_HEX\""));
        assertTrue(xml.contains(r.pronto));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsOddDurations() {
        OcrustarProntoExport.prepare(new int[25]);
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsBlankLabel() {
        OcrustarProntoExport.Result r = OcrustarProntoExport.prepare(repeatedTclStyle());
        OcrustarProntoExport.toIrplus(r, "TCL", "TV", " ");
    }
}
