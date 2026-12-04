package com.fensoft.c4;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Counts complete raw CAN signatures inside one explicit observation window. */
final class CanFivePressLearner {
    private final Map<String,Integer> counts=new TreeMap<>();
    private final int limit;
    private boolean active,overflow;
    private long frames;

    CanFivePressLearner(){this(4096);}
    CanFivePressLearner(int limit){this.limit=limit;}
    synchronized void start(){counts.clear();frames=0;overflow=false;active=true;}
    synchronized void cancel(){start();active=false;}
    synchronized boolean isActive(){return active;}
    synchronized boolean hasOverflowed(){return overflow;}
    synchronized long totalFrames(){return frames;}

    static String normalize(String bus,String frame){
        if(bus==null||bus.trim().isEmpty()||frame==null)return null;
        String[] parts=frame.trim().split("·",-1);
        if(parts.length!=3)return null;
        String idText=parts[0].trim();
        if(!idText.matches("(?i)0x[0-9a-f]{1,8}")||!parts[1].trim().matches("[0-8]"))return null;
        long id=Long.parseLong(idText.substring(2),16);
        if(id>0x1fffffffL)return null;
        int dlc=Integer.parseInt(parts[1].trim());
        String payload=parts[2].trim();
        String[] bytes=payload.isEmpty()?new String[0]:payload.split("\\s+");
        if(bytes.length!=dlc)return null;
        StringBuilder normalized=new StringBuilder(bus.trim()).append(" · ").append(String.format(Locale.ROOT,idText.length()==10||id>0x7ff?"0x%08X":"0x%03X",id)).append(" · ").append(dlc).append(" ·");
        for(String value:bytes){if(!value.matches("(?i)[0-9a-f]{2}"))return null;normalized.append(' ').append(value.toUpperCase(Locale.ROOT));}
        return normalized.toString();
    }

    synchronized void record(String bus,String frame){
        if(!active)return;
        String key=normalize(bus,frame);
        if(key==null)return;
        Integer count=counts.get(key);
        if(count==null&&counts.size()>=limit){overflow=true;active=false;counts.clear();return;}
        counts.put(key,count==null?1:Math.min(6,count+1));frames++;
    }

    synchronized List<String> finish(){
        active=false;
        List<String> result=new ArrayList<>();
        if(!overflow)for(Map.Entry<String,Integer> entry:counts.entrySet())if(entry.getValue()==5)result.add(entry.getKey());
        return result;
    }
}
