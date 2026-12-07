package com.chitu.lite;

import android.app.*;
import android.os.Bundle;
import org.json.*;

/** Two synthetic authorized vehicles plus an unsupported row, for emulator-only UI checks. */
public final class GarageFixtureInstrumentation extends Instrumentation {
    private String mode;
    @Override public void onCreate(Bundle args){super.onCreate(args);mode=args.getString("mode","seed");start();}
    private JSONObject car(String id,String name,String mac,String password,int distance,int proximity)throws Exception{
        return new JSONObject().put("id",id).put("mac",mac).put("carId",id).put("carName","赤兔").put("nickname",name).put("modelType",8).put("chituConfirmed",true)
            .put("uid","16909060").put("password",password).put("source","account").put("accountUid","16909060")
            .put("settings",new JSONObject().put("distance",distance).put("proximity",proximity));
    }
    @Override public void onStart(){Bundle out=new Bundle();int code=Activity.RESULT_CANCELED;
        try{Vault vault=new Vault(getTargetContext());JSONObject root=vault.load();JSONArray cars=root.optJSONArray("vehicles");
            boolean empty=(cars==null||cars.length()==0)&&root.optString("token").isBlank()&&!root.has("password");
            boolean fixture=root.optBoolean("qaGarageFixture")&&"SYNTH_GARAGE_ACCOUNT".equals(root.optString("token"));
            if(!empty&&!fixture)throw new IllegalStateException("Refusing to change non-fixture storage");
            if(mode.equals("cleanup"))vault.clear();
            else vault.save(new JSONObject().put("garageSchema",2).put("qaGarageFixture",true).put("token","SYNTH_GARAGE_ACCOUNT").put("uid","16909060").put("selectedVehicle","qa:A")
                .put("vehicles",new JSONArray().put(car("qa:A","通勤赤兔",Target.ID,"287454020",5,1)).put(car("qa:B","周末赤兔","AABBCC000002","287454021",20,0))
                    .put(new JSONObject().put("id","qa:C").put("carName","其他控制器").put("modelType",7).put("carId","qa:C").put("accountUid","16909060"))));
            out.putString("stream","PASS: synthetic multi-car fixture "+mode+"; no real network/BLE.\n");code=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("stream","FAIL: "+e.getClass().getSimpleName()+"\n");}finish(code,out);
    }
}
