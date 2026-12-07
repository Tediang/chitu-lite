package com.chitu.lite;

import android.app.*;
import android.os.Bundle;
import org.json.JSONObject;

/** Explicit emulator UI fixture. Refuses to overwrite any other saved credentials. */
public final class KeyShareFixtureInstrumentation extends Instrumentation {
    private String mode;
    @Override public void onCreate(Bundle args){super.onCreate(args);mode=args.getString("mode","seed");start();}
    @Override public void onStart(){
        Bundle out=new Bundle();int result=Activity.RESULT_CANCELED;
        try{
            Vault vault=new Vault(getTargetContext());JSONObject saved=vault.load();
            boolean synthetic=Target.ID.equals(saved.optString("mac"))&&"16909060".equals(saved.optString("uid"))&&"287454020".equals(saved.optString("password"))
                &&(!saved.has("token")||"SYNTH_OWNER_SESSION".equals(saved.optString("token")));
            if(saved.length()!=0&&!synthetic)throw new IllegalStateException("Refusing to change non-fixture credentials");
            if(mode.equals("cleanup"))vault.clear();
            else vault.save(new JSONObject().put("mac",Target.ID).put("uid","16909060").put("password","287454020").put("token","SYNTH_OWNER_SESSION"));
            out.putString("stream","PASS: synthetic share UI fixture "+mode+"; no network or vehicle.\n");result=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("stream","FAIL: "+e.getClass().getSimpleName()+"\n");}
        finish(result,out);
    }
}
