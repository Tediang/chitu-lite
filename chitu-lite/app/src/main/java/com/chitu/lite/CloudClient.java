package com.chitu.lite;

import android.os.Build;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public final class CloudClient {
    private static final String BASE="https://www.tailgdd.com/v1/api/";
    private final Vault vault;
    private final Diagnostics diagnostics;
    private final VehicleStore vehicles;
    private String token="";
    public CloudClient(Vault vault) throws Exception { this(vault,new Diagnostics()); }
    public CloudClient(Vault vault,Diagnostics diagnostics) throws Exception { this(vault,diagnostics,new okhttp3.OkHttpClient.Builder().connectTimeout(20,java.util.concurrent.TimeUnit.SECONDS).readTimeout(20,java.util.concurrent.TimeUnit.SECONDS).build()); }
    private final okhttp3.OkHttpClient http;
    private static final okhttp3.MediaType JSON=okhttp3.MediaType.get("application/json; charset=utf-8");
    // Injection is used by the offline emulator comparison; production uses standard TLS.
    public CloudClient(Vault vault,Diagnostics diagnostics,okhttp3.OkHttpClient http) throws Exception {
        this.vault=vault;this.diagnostics=diagnostics;this.http=http;vehicles=new VehicleStore(vault);token=vault.load().optString("token","");
    }
    private JSONObject post(String path,JSONObject body) throws Exception {
        return post(path,body,java.util.Collections.emptyMap(),true);
    }
    private JSONObject post(String path,JSONObject body,java.util.Map<String,String> query,boolean updateSession) throws Exception {
        okhttp3.HttpUrl.Builder url=okhttp3.HttpUrl.get(BASE).newBuilder().addPathSegments(path);
        for(java.util.Map.Entry<String,String> item:query.entrySet())url.addQueryParameter(item.getKey(),item.getValue());
        okhttp3.RequestBody requestBody=body==null?okhttp3.RequestBody.create((okhttp3.MediaType)null,new byte[0]):okhttp3.RequestBody.create(JSON,body.toString());
        okhttp3.Request request=new okhttp3.Request.Builder().url(url.build()).header("Authorization",token)
            .header("language","zh_CN").header("Forward-Service-Ip","localhost").post(requestBody).build();
        try(okhttp3.Response connection=http.newCall(request).execute()){
            int status=connection.code();diagnostics.add("云端 "+path+" HTTP="+status+" 协议="+connection.protocol());
            if(status==401){
                if(updateSession){token="";vault.update(saved->saved.remove("token"));}
                throw new IllegalStateException("服务器未接受当前登录会话，请重新登录");
            }
            if(status==429)throw new IllegalStateException("请求过于频繁，请稍后再试");
            if(!connection.isSuccessful())throw new IllegalStateException("服务器请求失败，HTTP "+status);
            if(connection.body()==null)throw new IllegalStateException("服务器没有返回内容");
            JSONObject response;
            try(InputStream in=connection.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] chunk=new byte[4096];int count;
                while((count=in.read(chunk))!=-1){if(out.size()+count>1048576)throw new IllegalStateException("服务器回复过大");out.write(chunk,0,count);}
                response=new JSONObject(out.toString("UTF-8"));
            }
            String code=response.optString("code","");
            diagnostics.add("云端业务码="+(code.matches("[A-Za-z0-9_-]{1,24}")?code:"未识别"));
            if(!code.equals("0"))throw new IllegalStateException("服务器未通过请求（业务码 "+(code.matches("[A-Za-z0-9_-]{1,24}")?code:"未识别")+"），请检查验证码或重新验证");
            String replacement=connection.header("Authorization");
            if(replacement!=null&&!replacement.isBlank()){
                if(path.equals("app/login"))response.put("_loginAuthorization",replacement);
                else if(updateSession){token=replacement;vault.update(saved->saved.put("token",replacement));}
                else diagnostics.add("验证/短信响应含会话头，按 P 的流程保留原会话（不记录内容）");
            }
            return response;
        }
    }
    public void sendCode(String phone, String ticket, String randstr) throws Exception {
        JSONObject verified=post("app/captcha/slider/verify",new JSONObject().put("ticket",ticket).put("randstr",randstr),java.util.Collections.emptyMap(),false);
        JSONObject data=verified.optJSONObject("data");
        if(data!=null&&data.has("passed")&&!data.optBoolean("passed"))throw new IllegalStateException("人机验证未通过，请重新验证");
        String pass=data==null?"":data.optString("captchaPassToken","");
        if(pass.isEmpty())throw new IllegalStateException("验证没有返回通过凭据，请重试");
        diagnostics.add("人机验证已返回通过凭据，开始请求登录短信");
        java.util.Map<String,String> query=new java.util.LinkedHashMap<>();query.put("phone",phone);query.put("captchaPassToken",pass);
        JSONObject sent=post("app/sms/loginCode",null,query,false);
        Object result=sent.opt("data");
        diagnostics.add("短信返回 data 类型="+(result instanceof Boolean?"布尔值 "+result:result instanceof JSONObject?"对象":result instanceof String?"字符串":result==null||result==JSONObject.NULL?"空":"其他"));
        diagnostics.add("登录短信接口已返回成功；实际送达需以手机短信为准");
    }
    public void login(String phone,String sms,String deviceId) throws Exception {
        JSONObject result=post("app/login",new JSONObject().put("macCode",deviceId).put("phone",phone).put("smsCode",sms).put("autoCompleteUserDetail","true"),java.util.Collections.emptyMap(),false);
        JSONObject data=result.optJSONObject("data");
        String uid=data==null?"":data.optString("uid","");Protocol.uint32(uid);
        String nextToken=result.optString("_loginAuthorization","");if(nextToken.isBlank())throw new IllegalStateException("登录没有返回会话令牌");
        vehicles.accountLogin(uid,nextToken);token=nextToken;
    }
    public void syncVehicles() throws Exception {vehicles.syncList(cars());}
    public JSONObject verifyVehicle(String id,boolean confirmed) throws Exception {
        JSONObject selected=vehicles.get(id);String carId=selected.optString("carId","");
        if(carId.isBlank())throw new IllegalStateException("请先同步账号车辆，再下载授权");
        if(!selected.optString("accountUid").equals(vault.load().optString("uid")))throw new IllegalStateException("当前账号与车辆不匹配，请同步车辆");
        post("app/centralControl/changeUsingCar",new JSONObject().put("carId",carId));
        JSONObject result=post("app/centralControl/carStatus",new JSONObject().put("phoneMode",Build.MODEL));
        JSONObject control=result.optJSONObject("data");if(control==null)throw new IllegalStateException("服务器没有返回车辆授权");
        vehicles.saveAuthorization(id,control,confirmed);return control;
    }
    public JSONArray cars() throws Exception {
        JSONObject response=post("app/userCarList",new JSONObject().put("containShare",true));
        JSONArray list=response.optJSONArray("data");if(list==null)throw new IllegalStateException("车辆列表格式不匹配");return list;
    }
    public void clearLocalSession() {token="";vault.clear();}
    public void reloadLocalSession() throws Exception {token=vault.load().optString("token","");}
}
