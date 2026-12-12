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
 private IrplusCodec.Signal signal(String proto,String address,String command){
  String body="Filetype: IR signals file\nVersion: 1\nname: Test\ntype: parsed\nprotocol: "+proto+"\naddress: "+address+"\ncommand: "+command+"\n";
  return IrplusCodec.decodePronto(FlipperIrCodec.read(body,"A","B").items.get(0).prontoHex);
 }
 private void near(int expected,int actual){assertEquals(expected,actual,20);}
 @Test public void sonyThreeFramesAndLsbOrder(){
  for(int width:new int[]{12,15,20}){
   IrplusCodec.Signal s=signal(width==12?"SIRC":"SIRC"+width,"01 00 00 00","01 00 00 00");
   assertEquals(40000,s.carrierHz,250);
   int len=2+width*2;assertEquals(len*3,s.microseconds.length);
   for(int f=0;f<3;f++){
    int i=f*len;near(2400,s.microseconds[i]);near(600,s.microseconds[i+1]);near(1200,s.microseconds[i+2]);near(600,s.microseconds[i+4]);
    near(1200,s.microseconds[i+2+7*2]);int sum=0;
    for(int k=i;k<i+len;k++)sum+=s.microseconds[k];
    assertEquals(45000,sum,len*14);
   }
  }
 }
 @Test public void pioneerTwoFrames(){
  IrplusCodec.Signal s=signal("Pioneer","01 00 00 00","02 00 00 00");
  assertEquals(40000,s.carrierHz,250);assertEquals(136,s.microseconds.length);
  near(8500,s.microseconds[0]);near(4225,s.microseconds[1]);near(1500,s.microseconds[3]);near(500,s.microseconds[5]);near(26000,s.microseconds[67]);
  assertArrayEquals(java.util.Arrays.copyOfRange(s.microseconds,0,68),java.util.Arrays.copyOfRange(s.microseconds,68,136));
 }
 @Test public void kaseikyoPackedFieldsAndChecksum(){
  IrplusCodec.Signal s=signal("Kaseikyo","21 34 12 01","56 01 00 00");
  assertEquals(38000,s.carrierHz,250);assertEquals(100,s.microseconds.length);near(3456,s.microseconds[0]);near(1728,s.microseconds[1]);
  int[] bytes=new int[6];for(int i=0;i<48;i++)if(s.microseconds[3+2*i]>864)bytes[i/8]|=1<<(i%8);
  assertArrayEquals(new int[]{0x34,0x12,0x24,0x61,0x55,0x10},bytes);near(74000,s.microseconds[99]);
 }
 @Test public void rawLongGapDoesNotOverflow(){
  IrplusCodec.Signal s=IrplusCodec.decodePronto(WinLircCodec.encode(38000,java.util.Arrays.asList(432,74000,432,130000)));
  assertEquals(4,s.microseconds.length);
  near(74000,s.microseconds[1]);near(130000,s.microseconds[3]);
 }
 @Test public void rejectsOutOfRangeSony(){
  String body="Filetype: IR signals file\nVersion: 1\nname: Test\ntype: parsed\nprotocol: SIRC\naddress: 20 00 00 00\ncommand: 01 00 00 00\n";
  assertTrue(FlipperIrCodec.read(body,"A","B").items.get(0).prontoHex.isEmpty());
 }
 @Test(expected=IllegalArgumentException.class) public void rejectsWrongHeader(){FlipperIrCodec.read("name: Test\ntype: raw\nfrequency: 38000\ndata: 500 500","A","B");}
}
