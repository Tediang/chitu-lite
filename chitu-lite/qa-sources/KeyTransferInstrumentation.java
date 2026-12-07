package com.chitu.lite;

import android.app.*;
import android.os.Bundle;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Projection and validation use synthetic values, without touching the vault or BLE. */
public final class KeyTransferInstrumentation extends Instrumentation {
    private int checks;
    private interface Action{void run()throws Exception;}
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private void fails(Action action,String name)throws Exception{try{action.run();throw new AssertionError(name);}catch(IllegalArgumentException expected){checks++;}}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();int result=Activity.RESULT_CANCELED;
        try{
            char[] pass="Synthetic share password".toCharArray();
            JSONObject source=new JSONObject().put("mac",Target.ID).put("uid","16909060").put("password","287454020").put("modelType",8).put("chituConfirmed",true).put("carName","赤兔 QA").put("token","SYNTH_CLOUD_SECRET").put("phone","SYNTH_PHONE");
            byte[] file=KeyTransfer.exportKey(source,pass);String raw=new String(KeyEnvelope.open(file,pass),StandardCharsets.UTF_8);
            JSONObject payload=new JSONObject(raw);check(payload.length()==7,"only explicit BLE/model/schema fields exported");
            check(!raw.contains("SYNTH_CLOUD_SECRET")&&!raw.contains("SYNTH_PHONE")&&!payload.has("token"),"cloud token and phone excluded");
            JSONObject imported=KeyTransfer.importKey(file,pass);
            check(imported.optString("uid").equals("16909060")&&imported.optString("password").equals("287454020"),"BLE credentials round trip");
            check(!imported.has("token")&&"import".equals(imported.optString("source")),"import has no cloud session");
            JSONObject other=new JSONObject(source.toString()).put("mac","AABBCCDDEEFF");check(KeyTransfer.importKey(KeyTransfer.exportKey(other,pass),pass).optString("mac").equals("AABBCCDDEEFF"),"another authorized Chitu can be shared");
            payload.put("mac","NOT_A_MAC");byte[] wrong=KeyEnvelope.seal(payload.toString().getBytes(StandardCharsets.UTF_8),pass);fails(()->KeyTransfer.importKey(wrong,pass),"malformed vehicle rejected on import");
            payload.put("mac",Target.ID).put("modelType",7);byte[] model=KeyEnvelope.seal(payload.toString().getBytes(StandardCharsets.UTF_8),pass);fails(()->KeyTransfer.importKey(model,pass),"other protocol rejected");
            payload.put("modelType",8).put("token","SYNTH_INJECTED");byte[] extra=KeyEnvelope.seal(payload.toString().getBytes(StandardCharsets.UTF_8),pass);check(!KeyTransfer.importKey(extra,pass).has("token"),"unexpected fields cannot inject cloud session");
            JSONObject old=new JSONObject().put("schema",1).put("modelType",8).put("mac",Target.ID).put("uid","16909060").put("password","287454020");byte[] oldFile=KeyEnvelope.seal(old.toString().getBytes(StandardCharsets.UTF_8),pass);check(KeyTransfer.importKey(oldFile,pass).optBoolean("chituConfirmed"),"old 0.1.5 share remains importable");
            out.putString("stream","PASS: "+checks+" Android key transfer checks; synthetic data, no vault/network/BLE.\n");result=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");}
        finish(result,out);
    }
}
