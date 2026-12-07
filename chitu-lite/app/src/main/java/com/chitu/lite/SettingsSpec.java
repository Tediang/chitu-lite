package com.chitu.lite;

/** Verified ECUV2 command IDs are filled from the original DEX literal table. */
public final class SettingsSpec {
    private SettingsSpec() {}
    public static final int PROX_GET=0x2030, PROX_SET=0x2031, DIST_GET=0x2032, DIST_SET=0x2033;
    public static final int SOUND_GET=0x2420, SOUND_SET=0x2421, HID_GET=0x2142, HID_SET=0x2140;
    // These are wire bytes. SDK OpCode ordinals 5/6 are converted by a1.encode.
    public static final int OPEN=1, CLOSE=0;
    public static boolean allowed(int command) {
        return command==PROX_GET||command==PROX_SET||command==DIST_GET||command==DIST_SET
            ||command==SOUND_GET||command==SOUND_SET||command==HID_GET||command==HID_SET;
    }
}
