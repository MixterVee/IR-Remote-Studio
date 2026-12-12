package com.mixtervee.irstudio;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public class OcrustarTransmitCodecTest {
 @Test public void shortFrameKnownHeaderAndDictionary(){
  byte[] f=OcrustarTransmitCodec.frames(38000,new int[]{560,560,560,560}).get(0);
  assertArrayEquals(new byte[]{-1,-1,-1,-1,(byte)0xD6,(byte)0xEF,0x09,(byte)0xFF,0x6F,0x23,0x23,0x23,0x23,-1,-1,-1,0,0},f);
 }
 @Test public void longTimingsNotPrescaled(){
  java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();
  OcrustarTransmitCodec.timing(b,9000);OcrustarTransmitCodec.timing(b,4500);
  assertArrayEquals(new byte[]{(byte)0xA8,0x46,(byte)0x94,0x23},b.toByteArray());
 }
 @Test public void fullFramesHaveChecksum(){
  int[] t=new int[140];for(int i=0;i<t.length;i++)t[i]=560;
  List<byte[]> frames=OcrustarTransmitCodec.frames(38000,t);
  assertEquals(2,frames.size());assertEquals(63,frames.get(0).length);assertEquals(24,frames.get(1).length);
  int sum=0;for(int i=0;i<62;i++)sum+=frames.get(0)[i]&255;
  assertEquals(OcrustarTransmitCodec.mangle((sum&240)|((sum>>>8)&15)),frames.get(0)[62]&255);
 }
 @Test(expected=IllegalArgumentException.class) public void rejectsAmbiguousTinyTiming(){OcrustarTransmitCodec.frames(38000,new int[]{16,560});}
}
