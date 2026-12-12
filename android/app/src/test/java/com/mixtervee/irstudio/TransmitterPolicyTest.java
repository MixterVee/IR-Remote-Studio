package com.mixtervee.irstudio;
import org.junit.Test;
import static org.junit.Assert.*;
public class TransmitterPolicyTest {
 @Test public void autoTracksPhysicalConnection(){assertTrue(TransmitterPolicy.useUsb("auto",true));assertFalse(TransmitterPolicy.useUsb("auto",false));}
 @Test public void manualPhoneNeverUsesUsb(){assertFalse(TransmitterPolicy.useUsb("phone",true));}
 @Test public void manualUsbNeverFallsBack(){assertTrue(TransmitterPolicy.useUsb("usb",false));}
 @Test public void rotationRequiresFullscreenAndConnectedUsb(){
 assertTrue(TransmitterPolicy.rotate("auto",true,true,true));
 assertFalse(TransmitterPolicy.rotate("auto",false,true,true));
 assertFalse(TransmitterPolicy.rotate("phone",true,true,true));
 assertFalse(TransmitterPolicy.rotate("auto",true,false,true));
 assertFalse(TransmitterPolicy.rotate("auto",true,true,false));
 }
 @Test public void unknownModeDefaultsAuto(){assertEquals("auto",TransmitterPolicy.normalize("other"));}
}
