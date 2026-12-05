package com.fensoft.c4;

/** Center-relative overlay offsets and screen-independent saved coordinates. */
final class RadarPosition {
    static final class Offset {
        final int x,y;
        Offset(int x,int y){this.x=x;this.y=y;}
    }
    private static int limit(int screen,int view){return (int)Math.max(0,((long)screen-view)/2);}
    private static int axis(int offset,int screen,int view,int snapPixels){
        int max=limit(screen,view),value=Math.max(-max,Math.min(max,offset));
        // Avoid magnetizing the whole travel range when the radar almost fills an axis.
        int snap=Math.min(Math.max(0,snapPixels),max/4);
        return snapPixels>0&&Math.abs(value)<=snap?0:value;
    }
    static Offset constrain(int x,int y,int width,int height,int radarWidth,int radarHeight,int snapPixels){
        return new Offset(axis(x,width,radarWidth,snapPixels),axis(y,height,radarHeight,snapPixels));
    }
    private static int restored(float fraction,int screen,int view){
        if(Float.isNaN(fraction)||Float.isInfinite(fraction))fraction=0;
        return Math.round(Math.max(-1,Math.min(1,fraction))*limit(screen,view));
    }
    static Offset restore(float x,float y,int width,int height,int radarWidth,int radarHeight){
        return new Offset(restored(x,width,radarWidth),restored(y,height,radarHeight));
    }
    static float fraction(int offset,int screen,int view){int max=limit(screen,view);return max==0?0:Math.max(-1,Math.min(1,offset/(float)max));}
}
