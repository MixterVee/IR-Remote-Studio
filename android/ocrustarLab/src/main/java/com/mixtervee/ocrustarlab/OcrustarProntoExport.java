package com.mixtervee.ocrustarlab;

import java.util.Arrays;
import java.util.Locale;

/**
 * Offline conversion of validated Ocrustar learned mark/space timings into the
 * raw PRONTO_HEX interchange format understood by IR Remote Studio.
 *
 * IMPORTANT: Ocrustar learning does not report the carrier. 38 kHz is an
 * explicit working assumption, not a measured property of the remote.
 * No USB writes or IR transmissions occur in this class.
 */
public final class OcrustarProntoExport {
    private OcrustarProntoExport() {}

    public static final int ASSUMED_CARRIER_HZ = 38000;
    private static final int MIN_PAIRS_BEFORE_GAP = 16;
    private static final int FRAME_GAP_US = 20000;
    private static final int MIN_POST_GAP_VALUES = 4;
    private static final double PRONTO_CLOCK_US = 0.241246;

    public static final class Result {
        public final String pronto;
        public final int pairs;
        public final int originalPairs;
        public final boolean removedRepeat;
        public final long durationUs;

        private Result(String pronto, int pairs, int originalPairs,
                       boolean removedRepeat, long durationUs) {
            this.pronto = pronto;
            this.pairs = pairs;
            this.originalPairs = originalPairs;
            this.removedRepeat = removedRepeat;
            this.durationUs = durationUs;
        }
    }

    /** Uses a conservative long inter-frame gap to drop later repeated frames. */
    public static Result prepare(int[] learned) {
        if (learned == null || learned.length < 24 || (learned.length & 1) != 0
                || learned.length > 2000) {
            throw new IllegalArgumentException("Expected 12..1000 complete mark/space pairs");
        }
        long total = 0;
        for (int us : learned) {
            if (us < 16 || us > 200000) {
                throw new IllegalArgumentException("Out-of-range IR duration " + us);
            }
            total += us;
            if (total >= 1_000_000) {
                throw new IllegalArgumentException("Learned waveform exceeds 1 second");
            }
        }
        int chosenLength = learned.length;
        for (int i = 1; i < learned.length; i += 2) {
            int pairsSoFar = (i + 1) / 2;
            if (learned[i] >= FRAME_GAP_US
                    && pairsSoFar >= MIN_PAIRS_BEFORE_GAP
                    && learned.length - i - 1 >= MIN_POST_GAP_VALUES) {
                chosenLength = i + 1; // keep the first frame's final gap
                break;
            }
        }
        int[] prefix = Arrays.copyOf(learned, chosenLength);
        long selectedUs = 0;
        for (int t : prefix) selectedUs += t;
        int divider = (int) Math.round(1_000_000.0
                / (ASSUMED_CARRIER_HZ * PRONTO_CLOCK_US));
        double effectiveHz = 1_000_000.0 / (divider * PRONTO_CLOCK_US);

        StringBuilder raw = new StringBuilder("0000");
        add(raw, divider);
        add(raw, prefix.length / 2); // once-only section
        add(raw, 0);                 // no repeat section
        for (int us : prefix) {
            int cycles = (int) Math.round(us * effectiveHz / 1_000_000.0);
            if (cycles < 1 || cycles > 65535) {
                throw new IllegalArgumentException("Timing cannot be expressed as Pronto");
            }
            add(raw, cycles);
        }
        return new Result(raw.toString(), prefix.length / 2,
                learned.length / 2, chosenLength != learned.length, selectedUs);
    }

    private static void add(StringBuilder output, int value) {
        output.append(' ').append(String.format(Locale.ROOT, "%04X", value));
    }

    public static String toIrplus(Result capture, String manufacturer,
                                  String model, String buttonName) {
        if (capture == null || capture.pronto == null) {
            throw new IllegalArgumentException("No validated IR capture");
        }
        String maker = required(manufacturer, "Manufacturer");
        String modelName = required(model, "Model");
        String button = required(buttonName, "Button");
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<irplus>\n"
                + "  <device manufacturer=\"" + xml(maker)
                + "\" model=\"" + xml(modelName)
                + "\" columns=\"12\" format=\"PRONTO_HEX\">\n"
                + "    <button label=\"" + xml(button)
                + "\" span=\"6\">" + capture.pronto + "</button>\n"
                + "  </device>\n"
                + "</irplus>\n";
    }

    private static String required(String input, String field) {
        String trimmed = input == null ? "" : input.trim();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            throw new IllegalArgumentException(field + " must contain 1..80 characters");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                throw new IllegalArgumentException(field + " contains a control character");
            }
        }
        return trimmed;
    }

    private static String xml(String input) {
        return input.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
