package com.mixtervee.irstudio;
/** Pure selection policy shared by the graphical and database transmit paths. */
final class TransmitterPolicy {
    static final String AUTO="auto", PHONE="phone", USB="usb";
    static String normalize(String mode){return PHONE.equals(mode)||USB.equals(mode)?mode:AUTO;}
    static boolean useUsb(String mode,boolean connected){return USB.equals(mode)||(!PHONE.equals(mode)&&connected);}
    static boolean rotate(String mode,boolean connected,boolean enabled,boolean fullscreen){return enabled&&fullscreen&&connected&&useUsb(mode,connected);}
}
