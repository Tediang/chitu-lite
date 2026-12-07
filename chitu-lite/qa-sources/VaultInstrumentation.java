package com.chitu.lite.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Base64;
import com.chitu.lite.Vault;
import org.json.JSONObject;

/** Separate test APK. Must only be run on the empty project emulator. */
public final class VaultInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();Vault vault=null;
        try{
            Context context=getTargetContext();vault=new Vault(context);
            if(vault.load().length()!=0)throw new IllegalStateException("Refusing to touch a nonempty credential store");
            try{
                JSONObject fixture=new JSONObject().put("token","SYNTHETIC_NOT_A_REAL_TOKEN").put("password","SYNTHETIC_NOT_A_REAL_PASSWORD");
                vault.save(fixture);
                check("SYNTHETIC_NOT_A_REAL_TOKEN".equals(vault.load().getString("token")),"Keystore round trip");
                SharedPreferences prefs=context.getSharedPreferences("vault",Context.MODE_PRIVATE);
                String sealed=prefs.getString("sealed","");
                check(!sealed.contains("SYNTHETIC")&&!sealed.contains("password"),"No plaintext credential fields in preferences");
                vault.save(fixture);
                check(!sealed.equals(prefs.getString("sealed","")),"Fresh GCM nonce for each save");
                byte[] bytes=Base64.decode(prefs.getString("sealed",""),Base64.NO_WRAP);bytes[bytes.length-1]^=1;
                prefs.edit().putString("sealed",Base64.encodeToString(bytes,Base64.NO_WRAP)).commit();
                boolean rejected=false;try{vault.load();}catch(Exception expected){rejected=true;}
                check(rejected,"Tampered encrypted credentials must be rejected");
            }finally{vault.clear();}
            check(vault.load().length()==0,"Clear removes credentials");
            out.putString("stream","PASS: "+checks+" Android Keystore storage checks; only synthetic fixtures used.\n");finish(Activity.RESULT_OK,out);
        }catch(Throwable e){out.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");finish(Activity.RESULT_CANCELED,out);}
    }
}
