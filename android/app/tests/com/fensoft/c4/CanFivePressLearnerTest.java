package com.fensoft.c4;

import java.util.List;

public final class CanFivePressLearnerTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void repeat(CanFivePressLearner learner, String bus, String frame, int count) {
        for (int i=0;i<count;i++) learner.record(bus,frame);
    }
    public static void main(String[] args) {
        CanFivePressLearner learner=new CanFivePressLearner();
        repeat(learner,"Confort","0x100 · 1 · 01",5);
        check(learner.totalFrames()==0,"ignore outside session");
        learner.start();
        repeat(learner,"Confort","0x100 · 1 · 01",4);
        repeat(learner,"Confort","0x101 · 1 · 01",5);
        repeat(learner,"Confort","0x102 · 1 · 01",6);
        repeat(learner,"Chargeur CD","0x101 · 1 · 01",1);
        repeat(learner,"Confort","0x101 · 1 · 02",2);
        List<String> candidates=learner.finish();
        check(candidates.size()==1&&candidates.get(0).contains("0x101"),"only exact-five whole-frame candidate, bus and payload distinct");
        check(learner.totalFrames()==18,"count all valid frames");
        repeat(learner,"Confort","0x101 · 1 · 01",1);
        check(learner.finish().equals(candidates),"results frozen after finish");
        learner.start();
        repeat(learner," Confort "," 0x00ab · 2 · aa   0b ",3);
        repeat(learner,"Confort","0xAB · 2 · AA 0B",2);
        candidates=learner.finish();
        check(candidates.size()==1&&candidates.get(0).contains("AA 0B"),"normalization");
        learner.start();
        for(String invalid:new String[]{"marker","0x100 · 2 · 00","0x20000000 · 1 · 00","0x100 · 9 · 00","0x100 · 1 · GG","0x100 · 1 · 100","0x100 · -1 · ","0x100 · 0 · FF"}) repeat(learner,"Confort",invalid,5);
        repeat(learner,"","0x100 · 1 · 00",5);
        check(learner.totalFrames()==0&&learner.finish().isEmpty(),"invalid input ignored");
        learner.start();repeat(learner,"Confort","0x1FFFFFFF · 0 · ",5);
        check(learner.finish().size()==1,"extended id and empty payload");
        learner.cancel();check(!learner.isActive()&&learner.totalFrames()==0&&learner.finish().isEmpty(),"cancel clears results");
        learner.start();repeat(learner,"Confort","0x100 · 1 · 01",5);
        learner.start();check(learner.finish().isEmpty(),"new session clears previous results");
        CanFivePressLearner bounded=new CanFivePressLearner(2);bounded.start();
        repeat(bounded,"Confort","0x100 · 1 · 00",5);
        repeat(bounded,"Confort","0x101 · 1 · 00",1);
        repeat(bounded,"Confort","0x102 · 1 · 00",1);
        check(bounded.hasOverflowed()&&!bounded.isActive()&&bounded.finish().isEmpty(),"overflow rejects partial results");
        bounded.start();check(!bounded.hasOverflowed(),"restart clears overflow");
        System.out.println("CanFivePressLearner: all checks passed");
    }
}
