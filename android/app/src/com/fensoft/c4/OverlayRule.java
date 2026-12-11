package com.fensoft.c4;

/** Each floating instance owns its monotonic trigger state. */
final class OverlayRule {
    private double previous=Double.NaN;private long until;private boolean active;
    private final java.util.Map<String,String> previousFields=new java.util.HashMap<>();
    boolean visibleChanges(DashboardLayout.Item i,java.util.Map<String,String> fields,long now){
        if(!i.enabled){previousFields.clear();until=0;return false;}
        boolean known=false;
        previousFields.keySet().retainAll(fields.keySet());
        for(java.util.Map.Entry<String,String> field:fields.entrySet()){
            String value=field.getValue();
            if(!PortablePanels.knownText(value)){previousFields.remove(field.getKey());continue;}
            known=true;String before=previousFields.put(field.getKey(),value);
            if(before!=null&&!before.equals(value))until=now+Math.max(1,i.seconds)*1000L;
        }
        if(!known){until=0;return false;}
        return now<until;
    }
    boolean visible(DashboardLayout.Item i,double value,boolean reverse,long now){
        if(!i.enabled){previous=Double.NaN;until=0;active=false;return false;}
        if("reverse".equals(i.trigger)){
            if(reverse)return true;
            DashboardLayout.Source reverseSource=i.inputs.get("reverse"),visibilitySource=i.inputs.get("parkingVisible");
            boolean noControls=(reverseSource==null||reverseSource.key.isEmpty())&&(visibilitySource==null||visibilitySource.key.isEmpty());
            // Radar levels are non-negative; -1 is the unavailable sentinel, not activity.
            return "radar".equals(i.type)&&noControls&&DashboardLayout.finite(value)&&value>0;
        }
        if("always".equals(i.trigger))return true;
        if(!DashboardLayout.finite(value)){previous=Double.NaN;until=0;active=false;return false;}
        if("change".equals(i.trigger)){
            if(DashboardLayout.finite(previous)&&Double.compare(previous,value)!=0)until=now+Math.max(1,i.seconds)*1000L;
            previous=value;return now<until;
        }
        if("above".equals(i.trigger)){active=active&&i.hysteresis>0?value>i.threshold-i.hysteresis:value>i.threshold;return active;}
        if("below".equals(i.trigger)){active=active&&i.hysteresis>0?value<i.threshold+i.hysteresis:value<i.threshold;return active;}
        return value!=0;
    }
}
