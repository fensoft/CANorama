package com.fensoft.c4;

import org.json.JSONObject;

public class SyncPairingTest {
    public static void main(String[] args)throws Exception {
        String first=SyncPairing.newToken(), second=SyncPairing.newToken();
        check(first.matches("[a-f0-9]{64}")&&!first.equals(second));
        JSONObject pending=new JSONObject().put("id","request-1").put("status","pending");
        check("pending".equals(SyncPairing.validate(pending,"phone-1")));
        JSONObject accepted=new JSONObject().put("id","account-1").put("status","accepted").put("account",new JSONObject().put("device_id","phone-1"));
        check("accepted".equals(SyncPairing.validate(accepted,"phone-1")));
        check("rejected".equals(SyncPairing.validate(new JSONObject().put("id","request-1").put("status","rejected"),"phone-1")));
        rejects(new JSONObject().put("status","accepted"));
        rejects(new JSONObject().put("id",42).put("status","pending"));
        rejects(new JSONObject().put("id","request-1").put("status","unknown"));
        accepted.getJSONObject("account").put("device_id","other-phone"); rejects(accepted);
        check(SyncPairing.retryable(408)&&SyncPairing.retryable(429)&&SyncPairing.retryable(503));
        check(!SyncPairing.retryable(401)&&!SyncPairing.retryable(404)&&!SyncPairing.retryable(422));
        SyncPairing.Pending saved=SyncPairing.begin("https://ha.example","phone-1",new JSONObject().put("device_name","Test"),1000);
        check(SyncPairing.pending()==saved&&saved.device.equals("phone-1"));
        check(saved.token.length()==64&&!saved.submitted);
        saved.submitted=true;check(SyncPairing.pending().submitted);
        SyncPairing.clear(saved);check(SyncPairing.pending()==null);
        System.out.println("PASS SyncPairingTest random tokens, pending/rejected and strict acceptance identity");
    }
    private static void rejects(JSONObject response)throws Exception {try{SyncPairing.validate(response,"phone-1");throw new AssertionError("Invalid acceptance trusted");}catch(java.io.IOException expected){}}
    private static void check(boolean value){if(!value)throw new AssertionError();}
}
