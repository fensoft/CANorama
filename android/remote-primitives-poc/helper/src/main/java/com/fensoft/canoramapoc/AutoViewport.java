package com.fensoft.canoramapoc;

import android.graphics.Rect;

/** Host panels can occlude a fixed-size buffer without resizing that buffer. */
final class AutoViewport {
    static Rect content(int width,int height,Rect visible) {
        Rect bounds=new Rect(0,0,Math.max(0,width),Math.max(0,height));
        if(visible==null)return bounds;
        Rect result=new Rect(visible);
        if(!result.intersect(bounds))result.setEmpty();
        return result;
    }
}
