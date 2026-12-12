package com.mixtervee.irstudio;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.usb.UsbManager;
import android.hardware.usb.UsbDevice;
final class TransmitterSettings {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("remote_mode",Context.MODE_PRIVATE);}
    static UsbManager manager(Context c){return (UsbManager)c.getSystemService(Context.USB_SERVICE);}
    static UsbDevice device(Context c){return OcrustarUsbLearner.findD552(manager(c));}
    static String mode(Context c){return TransmitterPolicy.normalize(prefs(c).getString("transmitter_mode_v1","auto"));}
    static boolean rotate(Context c){return prefs(c).getBoolean("usb_rotate_v1",true);}
    static boolean useUsb(Context c){return TransmitterPolicy.useUsb(mode(c),device(c)!=null);}
    static void set(Context c,String mode,boolean rotate){prefs(c).edit().putString("transmitter_mode_v1",TransmitterPolicy.normalize(mode)).putBoolean("usb_rotate_v1",rotate).apply();}
}
