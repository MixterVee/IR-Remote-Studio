package com.mixtervee.irstudio;

import org.w3c.dom.Element;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Convert supported irplus/LIRC formats into the existing raw Pronto transport.
 * LIRC hex strings are in on-air bit order (most significant written bit first).
 * Fixed NEC formats use their protocol-defined timings, rather than generic
 * SPACEENC timing attributes, which can contradict the named NEC protocol.
 */
final class WinLircCodec {
    private WinLircCodec() {}
    static final class InvalidCommand extends IllegalArgumentException {
        InvalidCommand(String reason) { super(reason); }
    }

    static boolean supports(String f) {
        return "WINLIRC_RAW".equals(f) || "WINLIRC_NEC1".equals(f)
                || "WINLIRC_NECx1".equals(f) || "WINLIRC_SPACEENC".equals(f);
    }

    static int attribute(Element e, String name, int fallback, int min, int max) {
        String raw = e.getAttribute(name).trim();
        if (raw.isEmpty()) return fallback;
        try {
            int n = Integer.parseInt(raw);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Invalid " + name + ": " + raw);
    }

    static int width(String raw, int columns, int fallback) {
        int n = raw.isEmpty() ? fallback : Integer.parseInt(raw);
        if (n < 1 || n > 500) throw new IllegalArgumentException("Invalid layout width.");
        return Math.max(1, Math.min(12, (int)Math.round(n * 12.0 / columns)));
    }

    static String label(String original) {
        StringBuilder out = new StringBuilder();
        original.codePoints().forEach(cp -> {
            String name;
            switch (cp) {
                case 0xf011: name = "Power"; break;
                case 0xf015: name = "Home"; break;
                case 0xf06c: name = "Eco"; break;
                case 0xf0d8: case 0xf062: case 0xf106: name = "Up"; break;
                case 0xf0d7: case 0xf063: case 0xf107: name = "Down"; break;
                case 0xf0d9: case 0xf060: case 0xf104: name = "Left"; break;
                case 0xf0da: case 0xf061: case 0xf105: name = "Right"; break;
                case 0xf04b: name = "Play"; break;
                case 0xf04c: name = "Pause"; break;
                case 0xf04d: name = "Stop"; break;
                case 0xf049: name = "Previous"; break;
                case 0xf04a: name = "Rewind"; break;
                case 0xf04e: name = "Fast Forward"; break;
                case 0xf050: name = "Next"; break;
                case 0xf052: name = "Eject"; break;
                case 0xf111: name = "Record"; break;
                case 0xf026: case 0xff581: name = "Mute"; break;
                case 0xf027: name = "Volume Down"; break;
                case 0xf028: name = "Volume Up"; break;
                case 0xf0e2: name = "Return"; break;
                case 0xf069: name = "Options"; break;
                default:
                    if (Character.getType(cp) == Character.PRIVATE_USE)
                        name = String.format(Locale.ROOT, "Icon %X", cp);
                    else { out.appendCodePoint(cp); return; }
            }
            out.append(name);
        });
        return out.toString().trim();
    }

    static String convert(Element device, Element button, String code) {
        String format = device.getAttribute("format");
        int frequency = attribute(device, "frequency", 38000, 10000, 100000);
        frequency = attribute(button, "frequency", frequency, 10000, 100000);
        int repeats = attribute(device, "repeat", 0, 0, 100);
        repeats = attribute(button, "repeat", repeats, 0, 100);
        if (repeats != 0 || !device.getAttribute("toggle-bit-pos").isEmpty()
                || !device.getAttribute("toggle-bit-type").isEmpty())
            throw new InvalidCommand("Repeat/toggle modifiers need additional support.");
        List<Integer> timings = new ArrayList<>();
        String[] tokens = code.trim().split("\\s+");
        if ("WINLIRC_RAW".equals(format)) {
            if (tokens.length < 2 || tokens.length > 9999)
                throw new InvalidCommand("Invalid raw timing count.");
            for (String token : tokens) {
                try {
                    int value = Integer.parseInt(token);
                    if (value <= 0) throw new NumberFormatException();
                    timings.add(value);
                } catch (NumberFormatException e) {
                    throw new InvalidCommand("Invalid raw timing.");
                }
            }
            if (timings.size() % 2 != 0) timings.add(10000);
        } else {
            boolean nec = "WINLIRC_NEC1".equals(format) || "WINLIRC_NECx1".equals(format);
            boolean shortHeader = "WINLIRC_NECx1".equals(format);
            int bits = attribute(device, "bits", 16, 1, 64);
            int pre = attribute(device, "pre-bits", nec ? 16 : 0, 0, 64);
            int hp = nec ? (shortHeader ? 4500 : 9000) : attribute(device,"header-pulse",0,0,1000000);
            int hs = nec ? 4500 : attribute(device,"header-space",0,0,1000000);
            int op = nec ? 560 : attribute(device,"one-pulse",0,1,1000000);
            int os = nec ? 1690 : attribute(device,"one-space",0,1,1000000);
            int zp = nec ? 560 : attribute(device,"zero-pulse",0,1,1000000);
            int zs = nec ? 560 : attribute(device,"zero-space",0,1,1000000);
            if (op <= 0 || os <= 0 || zp <= 0 || zs <= 0 || (hp == 0) != (hs == 0))
                throw new InvalidCommand("Missing or incomplete pulse/space timings.");
            if (hp > 0) { timings.add(hp); timings.add(hs); }
            if (tokens.length == 2 && pre > 0) {
                appendBits(timings,tokens[0],pre,op,os,zp,zs);
                appendBits(timings,tokens[1],bits,op,os,zp,zs);
            } else if (tokens.length == 1) {
                appendBits(timings,tokens[0],bits+pre,op,os,zp,zs);
            } else throw new InvalidCommand("Unexpected number of hex fields.");
            if (nec && bits+pre != 32) throw new InvalidCommand("NEC requires 32 bits.");
            timings.add(nec ? 560 : attribute(device,"gap-pulse",zp,1,1000000));
            timings.add(nec ? 40000 : attribute(device,"gap-space",10000,1,1000000));
        }
        return encode(frequency,timings);
    }

    private static void appendBits(List<Integer> out,String token,int bits,int op,int os,int zp,int zs) {
        if (bits < 1 || bits > 64 || !token.matches("(?i)0x[0-9a-f]+"))
            throw new InvalidCommand("Invalid LIRC hex field.");
        java.math.BigInteger value = new java.math.BigInteger(token.substring(2),16);
        if (value.bitLength() > bits)
            throw new InvalidCommand("Hex value exceeds declared bit width.");
        for(int i=bits-1;i>=0;i--) {
            boolean one=value.testBit(i);
            out.add(one?op:zp);out.add(one?os:zs);
        }
    }

    static String encode(int frequency,List<Integer> times) {
        int divisor=(int)Math.round(1_000_000.0/(frequency*0.241246));
        int actual=(int)Math.round(1_000_000.0/(divisor*0.241246));
        if (times.size()%2!=0 || times.size()>10000) throw new InvalidCommand("Invalid pulse pairs.");
        StringBuilder out=new StringBuilder(String.format(Locale.ROOT,"0000 %04X %04X 0000",divisor,times.size()/2));
        long total=0;
        for(int duration:times) {
            // Promote before multiplying: long IR gaps can overflow a 32-bit int.
            long word=Math.round((long)duration*actual/1_000_000.0);
            total+=duration;
            if(word<1||word>65535||total>=1_950_000)throw new InvalidCommand("Timing outside supported range.");
            out.append(String.format(Locale.ROOT," %04X",word));
        }
        String result=out.toString();
        IrplusCodec.decodePronto(result);
        return result;
    }
}
