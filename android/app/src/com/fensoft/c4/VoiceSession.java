package com.fensoft.c4;
/** Terminal result may be consumed only once; cancellation invalidates late callbacks. */
final class VoiceSession {
    private long epoch;
    private boolean listening;
    long begin(){listening=true;return ++epoch;}
    boolean same(long token){return token==epoch;}
    boolean current(long token){return listening&&token==epoch;}
    boolean accept(long token){if(!current(token))return false;listening=false;return true;}
    void cancel(){epoch++;listening=false;}
}
