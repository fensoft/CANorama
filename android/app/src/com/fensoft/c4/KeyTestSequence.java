package com.fensoft.c4;

/** Monotonic, one-shot countdown bound to the exact connection captured by the user's tap. */
final class KeyTestSequence {
    static final int COUNTDOWN_MS=3000,PULSE_MS=500;
    interface Binding {boolean current();}
    final int mask;private final long started;private final Binding binding;private boolean claimed,cancelled;
    KeyTestSequence(long now,int mask,Binding binding){if(mask<1||mask>15)throw new IllegalArgumentException("Choisissez au moins une KEY");this.mask=mask;started=now;this.binding=binding;}
    synchronized boolean current(){if(!binding.current())cancelled=true;return !cancelled;}
    synchronized int secondsRemaining(long now){return current()?(int)Math.max(0,(COUNTDOWN_MS-Math.max(0,now-started)+999)/1000):0;}
    synchronized boolean claim(long now){if(!current()||claimed)return false;if(now-started>COUNTDOWN_MS+1000){cancelled=true;return false;}if(now-started<COUNTDOWN_MS)return false;claimed=true;return true;}
    synchronized boolean maySend(long now){return current()&&claimed&&now-started<=COUNTDOWN_MS+1000;}
    synchronized void cancel(){cancelled=true;}
}
