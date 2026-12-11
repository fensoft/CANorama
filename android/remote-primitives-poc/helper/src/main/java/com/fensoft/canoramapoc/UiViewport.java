package com.fensoft.canoramapoc;
import org.json.*;

final class UiViewport {
    final long id;
    final int width,height;
    UiViewport(long id,int width,int height) {
        if(id<0||width<64||height<64||width>4096||height>4096)throw new IllegalArgumentException("Dimensions UI invalides");
        this.id=id;this.width=width;this.height=height;
    }
    static UiViewport parse(JSONObject o) throws JSONException {
        try { return new UiViewport(o.getLong("id"),o.getInt("width"),o.getInt("height")); }
        catch(IllegalArgumentException e){throw new JSONException(e.getMessage());}
    }
    JSONObject request() throws JSONException { return new JSONObject().put("v",1).put("op","viewport").put("id",id).put("width",width).put("height",height); }
}
