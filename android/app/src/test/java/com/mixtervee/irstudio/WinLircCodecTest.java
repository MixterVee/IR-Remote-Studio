package com.mixtervee.irstudio;
import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
public class WinLircCodecTest {
    private IrplusCodec.Remote read(String format,String attrs,String code) throws Exception {
        String xml="<irplus><device manufacturer=\"\" model=\"Test\" columns=\"12\" format=\""+format+"\" "+attrs+"><button label=\"&#61457;\" span=\"4\">"+code+"</button></device></irplus>";
        return IrplusCodec.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).get(0);
    }
    private IrplusCodec.Signal sig(IrplusCodec.Remote r){return IrplusCodec.decodePronto(r.items.get(0).prontoHex);}
    @Test public void necMsbAndLeadingZeros() throws Exception {
        IrplusCodec.Remote r=read("WINLIRC_NEC1","","0x20DF 0x10EF");
        assertEquals("Power",r.items.get(0).label);
        int[] t=sig(r).microseconds;assertEquals(68,t.length);assertEquals(9000,t[0],20);
        assertEquals(560,t[3],20);assertEquals(1690,t[7],20);
    }
    @Test public void samsungHeader() throws Exception {
        assertEquals(4500,sig(read("WINLIRC_NECx1","","0xE0E0 0x40BF")).microseconds[0],20);
    }
    @Test public void rawOddLength() throws Exception {
        int[] t=sig(read("WINLIRC_RAW","","8987 4447 588")).microseconds;
        assertEquals(4,t.length);assertEquals(8987,t[0],20);assertEquals(588,t[2],20);
    }
    @Test public void customSpaceEncoding() throws Exception {
        int[] t=sig(read("WINLIRC_SPACEENC","bits=\"32\" pre-bits=\"16\" frequency=\"37000\" header-pulse=\"3536\" header-space=\"1673\" one-pulse=\"423\" one-space=\"378\" zero-pulse=\"423\" zero-space=\"1266\" gap-pulse=\"423\" gap-space=\"378\"","0xBFFB 0xFAFF4346")).microseconds;
        assertEquals(100,t.length);assertEquals(3536,t[0],20);assertEquals(378,t[3],20);
    }
    @Test public void oversizedCodeNotGuessed() throws Exception {
        IrplusCodec.Item i=read("WINLIRC_NEC1","bits=\"16\" pre-bits=\"16\"","0x02FD 0x38C738").items.get(0);
        assertTrue(i.prontoHex.isEmpty());assertTrue(i.label.contains("needs capture"));
    }
}
