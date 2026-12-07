package com.chitu.lite;

/** A vehicle indication can arrive before Android finishes its GATT write. */
final class GattCompletion {
    private boolean writeFinished,replyFinished;
    void writeFinished(){writeFinished=true;}
    void replyFinished(){replyFinished=true;}
    boolean ready(){return writeFinished&&replyFinished;}
}
