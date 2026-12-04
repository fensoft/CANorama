package com.fensoft.c4;
import java.util.*;
public final class DbcSignalsTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static final String DBC="BO_ 416 TEST: 4 ECU\n SG_ speed : 0|8@1+ (0.5,1) [1|128.5] \"km/h\" ECU\n SG_ signed : 15|8@0- (1,0) [-128|127] \"\" ECU\n SG_ mode M : 16|8@1+ (1,0) [0|255] \"\" ECU\n SG_ variant m1 : 24|8@1+ (1,0) [0|255] \"\" ECU\nVAL_ 416 mode 0 \"Repos\" 1 \"Actif\" ;\n";
    public static void main(String[] args){
        DbcCatalogue dbc=new DbcCatalogue(DBC);
        check(dbc.signalDefinitions().size()==4,"all definitions exposed");
        List<DbcCatalogue.DecodedSignal> decoded=dbc.decode("Confort","0x1A0 · 4 · 0A FE 01 07");
        check(decoded.size()==4,"decode all active signals");
        check(decoded.get(0).value==6&&decoded.get(1).value==-2,"physical and signed Motorola");
        check(decoded.get(2).label.equals("Actif"),"VAL_ enumeration");
        check(dbc.savedSignal("Confort","416:mode","1").displayValue().contains("Actif"),"stored associations display decoded value and label");
        check(dbc.decode("Chargeur CD","0x1A0 · 4 · 0A FE 00 07").size()==3,"both CAN capture points and inactive mux ignored");
        check(dbc.decode("Confort","0x1A0 · 3 · 0A FE 01").isEmpty(),"DLC mismatch not decoded");
        String encoded=dbc.encodeSignal("416:speed",8,"0x1A0 · 4 · 00 FE 01 07");
        check(encoded.equals("0x1A0 · 4 · 0E FE 01 07"),"encode factor offset and preserve other bytes");
        encoded=dbc.encodeSignal("416:signed",-3,encoded);
        check(encoded.contains("0E FD 01 07"),"encode signed Motorola");
        encoded=dbc.encodeSignal("416:variant",9,null);
        check(encoded.equals("0x1A0 · 4 · 00 00 01 09"),"encode multiplexed signal selects matching mode");
        boolean rejected=false;try{dbc.encodeSignal("416:speed",1.1,null);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"unrepresentable value rejected");
        rejected=false;try{dbc.encodeSignal("416:speed",999,null);}catch(IllegalArgumentException e){rejected=true;}check(rejected,"out of range rejected");
        DbcSignalLearner learner=new DbcSignalLearner();learner.start(dbc);
        for(int i=0;i<5;i++)learner.record("Confort",String.format(Locale.ROOT,"0x1A0 · 4 · 0A %02X 00 00",i));
        List<DbcSignalLearner.Candidate> candidates=learner.finish();
        check(candidates.stream().anyMatch(c->c.signal.info.name.equals("speed")&&c.signal.value==6),"same signal five times despite other byte changes");
        check(candidates.stream().noneMatch(c->c.signal.info.name.equals("signed")),"other values not accumulated together");
        learner.start(dbc);for(int i=0;i<5;i++)learner.record("Confort","0x1A0 · 4 · 0A FE 00 00");
        List<DbcSignalLearner.Candidate> snapshot=learner.snapshot();
        check(learner.isActive()&&!snapshot.isEmpty(),"periodic analysis does not stop observation");
        learner.record("Confort","0x1A0 · 4 · 0A FE 00 00");
        check(learner.snapshot().isEmpty(),"periodic analysis excludes later sixth occurrence without resetting counts");
        check(snapshot.get(0).count==5,"selected snapshot remains immutable as new frames arrive");
        learner.start(dbc);for(int i=0;i<6;i++)learner.record("Confort","0x1A0 · 4 · 0A FE 00 00");check(learner.finish().isEmpty(),"six occurrences excluded");
        learner.start(dbc);for(int i=0;i<4;i++)learner.record("Confort","0x1A0 · 4 · 0A FE 00 00");check(learner.finish().isEmpty(),"four occurrences excluded");
        learner.cancel();check(!learner.isActive()&&learner.totalFrames()==0,"cancel reset");
        DbcCatalogue wide=new DbcCatalogue("BO_ 417 WIDE: 8 ECU\n SG_ unsigned64 : 7|64@0+ (1,0) [0|18446744073709551615] \"\" ECU\nBO_ 418 SIGNED: 8 ECU\n SG_ signed64 : 0|64@1- (1,0) [-9223372036854775808|9223372036854775807] \"\" ECU\n");
        check(wide.signalDefinitions().size()==2,"64-bit signals included");
        check(wide.decode("Confort","0x1A1 · 8 · FF FF FF FF FF FF FF FF").get(0).exactValue.equals("18446744073709551615"),"unsigned 64-bit precision preserved");
        check(wide.decode("Confort","0x1A2 · 8 · FF FF FF FF FF FF FF FF").get(0).exactValue.equals("-1"),"signed 64-bit negative");
        check(!new DbcCatalogue(DBC+"\nCM_ \"new version\";\n").fingerprint.equals(dbc.fingerprint),"DBC identity pinned");
        System.out.println("DBC signals and signal learning: all checks passed");
    }
}
