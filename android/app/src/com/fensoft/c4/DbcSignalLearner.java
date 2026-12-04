package com.fensoft.c4;
import java.util.*;

/** A session pins its DBC and counts signal/raw-value pairs, not complete payloads. */
final class DbcSignalLearner {
    static final class Candidate {final DbcCatalogue.DecodedSignal signal;int count;Candidate(DbcCatalogue.DecodedSignal signal){this.signal=signal;count=1;}}
    private final Map<String,Candidate> candidates=new TreeMap<>();
    private DbcCatalogue catalogue;private boolean active,overflow;private long frames;
    synchronized void start(DbcCatalogue catalogue){if(catalogue==null)throw new IllegalArgumentException("DBC indisponible");cancel();this.catalogue=catalogue;active=true;}
    synchronized void cancel(){active=false;overflow=false;frames=0;catalogue=null;candidates.clear();}
    synchronized boolean isActive(){return active;}
    synchronized boolean hasOverflowed(){return overflow;}
    synchronized long totalFrames(){return frames;}
    synchronized void record(String bus,String frame){if(!active)return;List<DbcCatalogue.DecodedSignal> decoded=catalogue.decode(bus,frame);frames++;for(DbcCatalogue.DecodedSignal signal:decoded){Candidate candidate=candidates.get(signal.associationKey);if(candidate==null){if(candidates.size()>=16384){active=false;overflow=true;candidates.clear();return;}candidates.put(signal.associationKey,new Candidate(signal));}else candidate.count=Math.min(6,candidate.count+1);}}
    synchronized List<Candidate> snapshot(){List<Candidate> result=new ArrayList<>();if(!overflow)for(Candidate candidate:candidates.values())if(candidate.count==5){Candidate copy=new Candidate(candidate.signal);copy.count=candidate.count;result.add(copy);}return result;}
    synchronized List<Candidate> finish(){active=false;return snapshot();}
}
