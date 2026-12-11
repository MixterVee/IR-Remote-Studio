package com.mixtervee.irstudio;

import java.util.Arrays;

/**
 * Strictly decodes the FE learned-payload byte stream from Ocrustar 045C:0132.
 * NO USB TX functions. This class is suitable for capture/export only.
 */
public final class OcrustarTimingDecoder {
    private OcrustarTimingDecoder() {}
    public static int[] decodeStrict(byte[] raw) {
        if (raw == null || raw.length < 12 || raw.length > 8192)
            throw new IllegalArgumentException("Raw signal length out of bounds");
        int[] values = new int[raw.length];
        int n = 0, carry = 0;
        long total = 0;
        for (byte item : raw) {
            int b = item & 0xFF;
            if (b == 0xFF) {
                carry += 4080;
                if (carry > 200000)
                    throw new IllegalArgumentException("Very long FF overflow duration");
                continue;
            }
            int micros = b * 16 + carry;
            carry = 0;
            if (micros < 16 || micros > 200000) {
                throw new IllegalArgumentException(
                        "Invalid duration " + micros + " us at index " + n);
            }
            values[n++] = micros;
            total += micros;
            if (total >= 1000000)
                throw new IllegalArgumentException("Captured signal exceeds one second");
        }
        if (carry != 0) throw new IllegalArgumentException("Incomplete FF overflow suffix");
        if (n < 12 || (n & 1) != 0 || n > 2000)
            throw new IllegalArgumentException("Unpaired or excessive IR timings (" + n + ")");
        return Arrays.copyOf(values, n);
    }
}
