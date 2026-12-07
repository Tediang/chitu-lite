package com.chitu.lite;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.json.JSONObject;

/** A share carries one vehicle's BLE credentials, never the account session or garage. */
public final class KeyTransfer {
    private KeyTransfer(){}
    private static JSONObject credentials(JSONObject source) throws Exception {
        String mac=VehicleIdentity.normalize(source.optString("mac"));
        String uid=source.optString("uid",""),password=source.optString("password","");Protocol.uint32(uid);Protocol.uint32(password);
        return new JSONObject().put("mac",mac).put("uid",uid).put("password",password).put("carName",VehicleStore.label(source)).put("modelType",8).put("chituConfirmed",true);
    }
    public static byte[] exportKey(JSONObject car,char[] password) throws Exception {
        if(!VehicleStore.authorized(car))throw new IllegalArgumentException("请先取得这辆赤兔的有效蓝牙授权");
        byte[] plain=credentials(car).put("schema",2).toString().getBytes(StandardCharsets.UTF_8);
        try{return KeyEnvelope.seal(plain,password);}finally{Arrays.fill(plain,(byte)0);}
    }
    public static JSONObject importKey(byte[] file,char[] password) throws Exception {
        byte[] plain=KeyEnvelope.open(file,password);
        try{
            JSONObject payload;
            try{payload=new JSONObject(new String(plain,StandardCharsets.UTF_8));}catch(Exception e){throw new IllegalArgumentException("钥匙内容格式不匹配");}
            int schema=payload.optInt("schema",-1);
            if(payload.optInt("modelType",-1)!=8)throw new IllegalArgumentException("车辆协议不匹配");
            if(schema==1){if(!Target.matches(payload.optString("mac")))throw new IllegalArgumentException("旧版钥匙不属于原先的赤兔");payload.put("carName","赤兔");}
            else if(schema!=2||!payload.optBoolean("chituConfirmed"))throw new IllegalArgumentException("不是支持的赤兔钥匙格式");
            return credentials(payload).put("source","import").put("importedAt",System.currentTimeMillis());
        }finally{Arrays.fill(plain,(byte)0);}
    }
}
