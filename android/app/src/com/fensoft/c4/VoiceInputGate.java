package com.fensoft.c4;
import java.util.*;
/** Raw CAN pulses are coalesced until a quiet gap; decoded signals use actual edges. */
final class VoiceInputGate {
    private final Map<String,Long> last=new HashMap<>();
    private final Map<String,Boolean> levels=new HashMap<>();
    boolean pulse(String key,long now){Long previous=last.put(key,now);return previous==null||now<previous||now-previous>400;}
    boolean level(String key,boolean active){Boolean previous=levels.put(key,active);return active&&!Boolean.TRUE.equals(previous);}
}
