package com.chitu.lite;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import org.json.*;
import okhttp3.*;
import okio.Buffer;

/** Multi-vehicle isolation, migration and wrong-vehicle server replies. No network/BLE. */
public final class GarageInstrumentation extends Instrumentation {
    private int checks;
    private interface Action{void run()throws Exception;}
    private void check(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
    private void fails(Action action,String name)throws Exception{try{action.run();throw new AssertionError(name);}catch(IllegalArgumentException|IllegalStateException expected){checks++;}}
    private static JSONObject row(String id,String name,int model)throws Exception{return new JSONObject().put("carId",id).put("carName",name).put("frame","FRAME-"+id).put("modelType",model);}
    private static JSONObject control(String id,String mac,String password)throws Exception{return row(id,"赤兔",8).put("mac",mac).put("passwordInfo",new JSONObject().put("main",password));}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle out=new Bundle();int result=Activity.RESULT_CANCELED;
        Context isolated=new ContextWrapper(getTargetContext()){@Override public SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences("garage-qa-"+name,mode);}};
        Vault vault=new Vault(isolated);
        try{
            vault.clear();vault.save(new JSONObject().put("token","SYNTH_OLD_TOKEN").put("uid","2001").put("mac",Target.ID).put("password","1001"));
            VehicleStore store=new VehicleStore(vault);JSONObject legacy=store.selected();
            check(VehicleStore.authorized(legacy),"legacy single key migrates and remains usable");
            check(!vault.load().has("password")&&"SYNTH_OLD_TOKEN".equals(vault.load().optString("token")),"BLE password separated from account session");
            store.accountLogin("2001","SYNTH_ACCOUNT");store.syncList(new JSONArray().put(row("A","赤兔 A",8)).put(row("B","赤兔 B",8)).put(row("C","另一协议",7)));
            String a="car:2001:A",b="car:2001:B";
            store.saveAuthorization(a,control("A",Target.ID,"1001"),false);check(store.snapshot().getJSONArray("vehicles").length()==3,"legacy key and cloud row merge after proven matching MAC");store.settings(a,new JSONObject().put("distance",5).put("proximity",1));
            store.saveAuthorization(b,control("B","AABBCC000002","1002"),false);store.settings(b,new JSONObject().put("distance",20).put("proximity",0));store.select(a);
            check(store.selected().getString("password").equals("1001"),"select A uses only A key");
            check(store.get(b).getString("password").equals("1002"),"B key preserved when selecting A");
            check(store.get(a).getJSONObject("settings").getInt("distance")==5&&store.get(b).getJSONObject("settings").getInt("distance")==20,"settings isolated per car");
            check(store.get(a).getJSONObject("settings").getInt("proximity")==1&&store.get(b).getJSONObject("settings").getInt("proximity")==0,"sensing switches independent");
            fails(()->store.saveAuthorization(a,control("B","AABBCC000002","9999"),true),"wrong server carId rejected");
            fails(()->store.saveAuthorization(a,control("A","AABBCC000099","9999"),true),"changed MAC rejected");
            check(store.get(a).getString("password").equals("1001"),"rejected authorization cannot overwrite A key");
            fails(()->store.saveAuthorization("car:2001:C",control("C","AABBCC000003","1003").put("modelType",7),true),"unsupported protocol rejected");
            store.syncList(new JSONArray().put(row("A","赤兔 A",8)).put(row("B","赤兔 B",8)).put(row("D","未知车型",8)));
            fails(()->store.saveAuthorization("car:2001:D",control("D","AABBCC000004","1004").put("carName","未知车型"),false),"unknown model requires confirmation");
            store.saveAuthorization("car:2001:D",control("D","AABBCC000004","1004").put("carName","未知车型"),true);
            check(VehicleStore.authorized(store.get("car:2001:D")),"confirmed Chitu still requires valid ECUV2 credentials");
            JSONObject shared=control("B","AABBCC000002","1111").put("shareCarFlag",true);shared.getJSONObject("passwordInfo").put("children",new JSONArray().put("2222"));store.saveAuthorization(b,shared,true);
            check(store.get(b).getString("password").equals("2222"),"official shared car uses child key");
            JSONObject imported=new JSONObject().put("mac","AABBCC000005").put("uid","9001").put("password","1005").put("carName","朋友的赤兔").put("modelType",8).put("chituConfirmed",true).put("token","MUST_NOT_IMPORT");
            store.addImported(imported);check(vault.load().getString("uid").equals("2001")&&vault.load().getString("token").equals("SYNTH_ACCOUNT"),"import cannot replace account identity/session");
            check(store.selected().getString("uid").equals("9001")&&!store.selected().has("token"),"imported BLE user scoped to its own car");
            check(store.get(a).getString("password").equals("1001"),"import leaves other car keys intact");
            store.syncList(new JSONArray().put(row("B","赤兔 B",8)));
            fails(()->store.get(a),"unbound account car removed on sync");
            check(store.get("ble:AABBCC000005").getString("uid").equals("9001"),"independently imported car survives account sync");
            store.accountLogin("3001","SYNTH_NEW_ACCOUNT");
            fails(()->store.get(b),"different login cannot reuse old account car key");
            check(store.get("ble:AABBCC000005").getString("password").equals("1005"),"new login preserves explicit imported keys");
            String before=vault.load().toString();fails(()->vault.update(root->{root.put("token","MUTATED");throw new IllegalStateException("abort");}),"atomic update can abort");check(vault.load().toString().equals(before),"aborted update is not persisted");
            final String[] requested={""};
            OkHttpClient http=new OkHttpClient.Builder().addInterceptor(chain->{try{Request request=chain.request();String path=request.url().encodedPath();String body;
                if(path.endsWith("changeUsingCar")){Buffer buffer=new Buffer();request.body().writeTo(buffer);requested[0]=new JSONObject(buffer.readUtf8()).optString("carId");body="{\"code\":0}";}
                else if(path.endsWith("carStatus"))body=new JSONObject().put("code",0).put("data",control("WRONG","AABBCC000099","9999")).toString();
                else if(path.endsWith("app/login"))body="{\"code\":0,\"data\":{\"uid\":\"invalid\"}}";
                else throw new java.io.IOException("Unexpected offline request");
                return new Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("OK").header("Authorization","SYNTH_RESPONSE_TOKEN").body(ResponseBody.create(MediaType.get("application/json"),body)).build();
                }catch(Exception e){throw new java.io.IOException("Offline response fixture failed",e);}
            }).build();
            store.syncList(new JSONArray().put(row("Z","赤兔 Z",8)));String z="car:3001:Z";CloudClient cloud=new CloudClient(vault,new Diagnostics(),http);
            fails(()->cloud.verifyVehicle(z,true),"client rejects wrong vehicle after selecting server car");check(requested[0].equals("Z")&&!VehicleStore.authorized(store.get(z)),"server selection uses Z and wrong reply cannot authorize it");
            String session=vault.load().getString("token");fails(()->cloud.login("13800000000","123456","SYNTH_DEVICE"),"invalid login uid rejected");check(session.equals(vault.load().getString("token"))&&vault.load().getString("uid").equals("3001"),"failed login cannot change active account session");
            vault.save(new JSONObject().put("mac",Target.ID).put("uid","9001").put("password","1005").put("source","import"));VehicleStore oldImport=new VehicleStore(vault);check(!vault.load().has("uid")&&oldImport.selected().getString("uid").equals("9001"),"legacy imported UID is not mistaken for account login");
            out.putString("stream","PASS: "+checks+" multi-vehicle migration/isolation/cloud checks; synthetic data only, no network/BLE.\n");result=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");}
        finally{vault.clear();}
        finish(result,out);
    }
}
