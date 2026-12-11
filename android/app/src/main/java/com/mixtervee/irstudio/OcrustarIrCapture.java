package com.mixtervee.irstudio;

import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.SystemClock;

import java.util.Locale;

/**
 * Isolated IR learning transport for tested Ocrustar D552 (045C:0132).
 *
 * USB command allowlist: FC hello, FA hello acknowledgement, FE learn, FD stop.
 * No firmware, configuration, reset, or IR transmission commands.
 */
public final class OcrustarIrCapture {
    public static final int VID = 0x045C;
    public static final int PID = 0x0132;
    private static final int OUT = 0x02;
    private static final int IN = 0x82;
    private static final long TIME_LIMIT_MS = 15000L;
    private static final byte[] HELLO = {(byte) 0xFC, (byte) 0xFC, (byte) 0xFC, (byte) 0xFC};
    private static final byte[] ACK = {(byte) 0xFA, (byte) 0xFA, (byte) 0xFA, (byte) 0xFA};
    private static final byte[] LEARN_ON = {(byte) 0xFE, (byte) 0xFE, (byte) 0xFE, (byte) 0xFE};
    private static final byte[] LEARN_OFF = {(byte) 0xFD, (byte) 0xFD, (byte) 0xFD, (byte) 0xFD};

    private OcrustarIrCapture() {}

    public static boolean matches(UsbDevice device) {
        return device != null && device.getVendorId() == VID && device.getProductId() == PID;
    }

    public static UsbDevice find(UsbManager manager) {
        if (manager == null) return null;
        for (UsbDevice device : manager.getDeviceList().values()) {
            if (matches(device)) return device;
        }
        return null;
    }

    public static final class Result {
        public final String pronto;
        public final String report;
        public final int pairs;
        public final boolean removedRepeats;
        private Result(String pronto, String report, int pairs, boolean removedRepeats) {
            this.pronto = pronto;
            this.report = report;
            this.pairs = pairs;
            this.removedRepeats = removedRepeats;
        }
        public boolean successful() { return pronto != null; }
    }

    private static final class Port {
        final UsbInterface iface;
        final UsbEndpoint in, out;
        Port(UsbInterface iface, UsbEndpoint in, UsbEndpoint out) {
            this.iface = iface;
            this.in = in;
            this.out = out;
        }
    }

    private static Port findPort(UsbDevice d) {
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface iface = d.getInterface(i);
            UsbEndpoint in = null, out = null;
            for (int j = 0; j < iface.getEndpointCount(); j++) {
                UsbEndpoint ep = iface.getEndpoint(j);
                if (ep.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                if (ep.getAddress() == IN) in = ep;
                if (ep.getAddress() == OUT) out = ep;
            }
            if (in != null && out != null) return new Port(iface, in, out);
        }
        return null;
    }

    private static boolean starts(byte[] data, int prefix) {
        return data != null && data.length >= 4
                && (data[0] & 0xFF) == prefix && (data[1] & 0xFF) == prefix
                && (data[2] & 0xFF) == prefix && (data[3] & 0xFF) == prefix;
    }

    private static byte[] read(UsbDeviceConnection usb, UsbEndpoint ep, int timeout) {
        byte[] buffer = new byte[1024];
        int count = usb.bulkTransfer(ep, buffer, buffer.length, timeout);
        if (count <= 0) return null;
        byte[] result = new byte[count];
        System.arraycopy(buffer, 0, result, 0, count);
        return result;
    }

    private static void send(UsbDeviceConnection usb, UsbEndpoint ep, byte[] command) {
        int written = usb.bulkTransfer(ep, command, command.length, 1500);
        if (written != command.length)
            throw new IllegalStateException("USB command transfer failed (" + written + ")");
    }

    private static String hexStart(byte[] bytes, int limit) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(limit, bytes.length); i++) {
            if (i > 0) b.append(' ');
            b.append(String.format(Locale.ROOT, "%02X", bytes[i] & 0xFF));
        }
        return b.toString();
    }

    /** Call only on a background thread, once permission has been granted. */
    public static Result capture(UsbManager manager, UsbDevice device, Runnable onReady) {
        StringBuilder log = new StringBuilder("Ocrustar 045C:0132 IR capture only\n");
        UsbDeviceConnection usb = null;
        Port port = null;
        boolean claimed = false;
        boolean learningMayHaveStarted = false;
        String pronto = null;
        int pairs = 0;
        boolean trimmed = false;
        try {
            if (!matches(device))
                throw new IllegalArgumentException("Unsupported USB device");
            if (!manager.hasPermission(device))
                throw new IllegalStateException("USB permission not granted");
            port = findPort(device);
            if (port == null)
                throw new IllegalStateException("Expected bulk 0x82/0x02 endpoints not found");
            usb = manager.openDevice(device);
            if (usb == null)
                throw new IllegalStateException("Could not open USB device");
            claimed = usb.claimInterface(port.iface, false);
            if (!claimed)
                throw new IllegalStateException("Could not claim USB interface");
            send(usb, port.out, HELLO);
            byte[] identity = read(usb, port.in, 1500);
            if (!starts(identity, 0xFC) || identity.length < 6
                    || (identity[4] & 0xFF) != 0x70
                    || (identity[5] & 0xFF) != 0x01) {
                throw new IllegalStateException("Unexpected firmware identity: "
                        + (identity == null ? "none" : hexStart(identity, 16)));
            }
            log.append("D552 identity verified: ").append(hexStart(identity, 6)).append('\n');
            send(usb, port.out, ACK);
            learningMayHaveStarted = true; // guarantee STOP even if USB write fails
            send(usb, port.out, LEARN_ON);
            log.append("Learning started. Aim an IR-emitting remote at the receiver.\n");
            if (onReady != null) onReady.run();

            OcrustarCaptureAssembler assembler = new OcrustarCaptureAssembler();
            long deadline = SystemClock.elapsedRealtime() + TIME_LIMIT_MS;
            int packets = 0;
            while (SystemClock.elapsedRealtime() < deadline) {
                long remain = deadline - SystemClock.elapsedRealtime();
                byte[] packet = read(usb, port.in,
                        (int) Math.min(400, Math.max(1, remain)));
                if (packet == null) continue;
                packets++;
                assembler.accept(packet);
                if (assembler.isComplete()) {
                    byte[] payload = assembler.getPayload();
                    int[] timings = OcrustarTimingDecoder.decodeStrict(payload);
                    OcrustarProntoExport.Result converted = OcrustarProntoExport.prepare(timings);
                    pronto = converted.pronto;
                    pairs = converted.pairs;
                    trimmed = converted.removedRepeat;
                    log.append("Complete: ").append(payload.length).append(" bytes; ")
                        .append(timings.length).append(" durations; ")
                        .append(pairs).append(" Pronto pairs.\n");
                    log.append("Repeated section clipped: ").append(trimmed).append('\n');
                    log.append("Carrier assumed 38 kHz (not measured).\n");
                    break;
                }
            }
            if (pronto == null) {
                log.append("No fully validated IR capture within 15 seconds (")
                   .append(packets).append(" USB packets).\n");
                if (assembler.hasHeader()) {
                    log.append("FE header received; payload ")
                        .append(assembler.getReceivedLength()).append('/')
                        .append(assembler.getExpectedLength()).append(" bytes.\n");
                }
                log.append("Check remote IR output using a phone camera and known IR control.\n");
            }
        } catch (Exception failure) {
            log.append("Capture failed: ").append(failure.getClass().getSimpleName())
                    .append(": ").append(failure.getMessage()).append('\n');
            pronto = null;
        } finally {
            if (usb != null) {
                if (learningMayHaveStarted && port != null) {
                    try {
                        send(usb, port.out, LEARN_OFF);
                        log.append("Learning STOP sent.\n");
                    } catch (Exception failure) {
                        log.append("WARNING: learning STOP failed: ")
                                .append(failure.getMessage()).append('\n');
                        pronto = null; // never offer incomplete cleanup as verified capture
                    }
                }
                if (claimed && port != null) {
                    try { usb.releaseInterface(port.iface); }
                    catch (Exception error) {
                        log.append("USB release problem: ")
                            .append(error.getMessage()).append('\n');
                        pronto = null;
                    }
                }
                usb.close();
                log.append("USB connection closed. No IR playback sent.\n");
            }
        }
        return new Result(pronto, log.toString(), pairs, trimmed);
    }
}
