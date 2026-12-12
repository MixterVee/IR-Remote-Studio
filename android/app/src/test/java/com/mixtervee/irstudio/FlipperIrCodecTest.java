package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
public class FlipperIrCodecTest {
 @Test public void importsMixedSignals(){
 String body="Filetype: IR signals file\nVersion: 1\n#\nname: Power\ntype: parsed\nprotocol: NEC\naddress: 01 00 00 00\ncommand: 02 00 00 00\n#\nname: Raw\ntype: raw\nfrequency: 38000\ndata: 500 1000 500\n#\nname: Unsupported\ntype: parsed\nprotocol: RC5\naddress: 01 00 00 00\ncommand: 02 00 00 00\n";
 IrplusCodec.Remote r=FlipperIrCodec.read(body,"Brand","Model");
 assertEquals(3,r.items.size());assertEquals(68,IrplusCodec.decodePronto(r.items.get(0).prontoHex).microseconds.length);assertEquals(4,IrplusCodec.decodePronto(r.items.get(1).prontoHex).microseconds.length);assertTrue(r.items.get(2).prontoHex.isEmpty());
 }
 @Test public void necExtendedAndSamsung(){
 for(String proto:new String[]{"NECext","Samsung32","NEC42","NEC42ext"}){
 String body="Filetype: IR signals file\nVersion: 1\nname: Test\ntype: parsed\nprotocol: "+proto+"\naddress: 01 00 00 00\ncommand: 02 00 00 00\n";
 assertFalse(FlipperIrCodec.read(body,"A","B").items.get(0).prontoHex.isEmpty());
 }
 }
 @Test(expected=IllegalArgumentException.class) public void rejectsWrongHeader(){FlipperIrCodec.read("name: Test\ntype: raw\nfrequency: 38000\ndata: 500 500","A","B");}
}
