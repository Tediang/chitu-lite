package com.chitu.lite;

import android.app.*;
import android.os.Bundle;
import dalvik.system.PathClassLoader;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import okhttp3.*;
import okio.Buffer;
import org.json.JSONObject;

/** Invokes P's actual SMS method and C's method with synthetic, intercepted replies. */
public final class SmsComparisonInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
    private static final MediaType JSON=MediaType.get("application/json; charset=utf-8");
    private static final String START="SYNTHETIC_SESSION",PASS="SYNTHETIC +/=?",TICKET="SYNTHETIC_TICKET",RAND="SYNTHETIC_RAND";
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle output=new Bundle();Vault vault=new Vault(new android.content.ContextWrapper(getTargetContext()){@Override public android.content.SharedPreferences getSharedPreferences(String name,int mode){return super.getSharedPreferences("sms-qa-"+name,mode);}});boolean touched=false;int resultCode=Activity.RESULT_CANCELED;
        try{
            vault.clear();
            // Earlier QA runner could be terminated by finish() before its finally block.
            JSONObject previous=vault.load();
            if(previous.length()==1&&START.equals(previous.optString("token")))vault.clear();
            check(vault.load().length()==0,"refuse to overwrite nonempty vault");
            File reference=new File(getTargetContext().getCodeCacheDir(),"sms-reference.apk");
            if(reference.exists()&&!reference.delete())throw new IOException("Cannot replace QA reference");
            try(InputStream in=new FileInputStream("/data/local/tmp/chitu-sms-reference.apk");OutputStream out=new FileOutputStream(reference)){
                if(!reference.setReadOnly())throw new IOException("QA DEX must be read only");
                byte[] bytes=new byte[8192];int count;while((count=in.read(bytes))!=-1)out.write(bytes,0,count);
            }
            List<String> captured=new ArrayList<>();
            OkHttpClient client=new OkHttpClient.Builder().addInterceptor(chain->{
                // Run the real default header interceptor, then return fixtures without a socket.
                Interceptor.Chain noNetwork=(Interceptor.Chain)Proxy.newProxyInstance(Interceptor.Chain.class.getClassLoader(),new Class[]{Interceptor.Chain.class},(proxy,method,args)->{
                    if(method.getName().equals("request"))return chain.request();
                    if(method.getName().equals("proceed")){
                        Request request=(Request)args[0];Buffer body=new Buffer();request.body().writeTo(body);
                        captured.add(request.method()+" "+request.url()+"\n"+request.headers()+"\n"+body.readUtf8());
                        String response=request.url().encodedPath().endsWith("slider/verify")?new JSONObject().put("code",0).put("data",new JSONObject().put("passed",true).put("captchaPassToken",PASS)).toString():"{\"code\":0,\"data\":true}";
                        return new Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("OK")
                            .header("Authorization","SYNTHETIC_REPLACEMENT").body(ResponseBody.create(JSON,response)).build();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
                return new okhttp3.internal.http.BridgeInterceptor(CookieJar.NO_COOKIES).intercept(noNetwork);
            }).build();
            ClassLoader loader=new PathClassLoader(reference.getAbsolutePath(),getClass().getClassLoader());
            Class<?> lookup=loader.loadClass("com.bikematch.once.TailgLookup");
            Object p=lookup.getConstructor(String.class,OkHttpClient.class).newInstance(START,client);
            lookup.getMethod("finishSliderAndSendCode",String.class,String.class,String.class).invoke(p,"13800000000",TICKET,RAND);
            check(captured.size()==2,"P makes verify then SMS only");List<String> expected=new ArrayList<>(captured);captured.clear();
            vault.save(new JSONObject().put("token",START));touched=true;
            Diagnostics diagnostics=new Diagnostics();CloudClient c=new CloudClient(vault,diagnostics,client);
            c.sendCode("13800000000",TICKET,RAND);
            check(captured.size()==2,"C makes verify then SMS only");
            check(expected.equals(captured),"P and C request method URL headers and body must match");
            check(START.equals(vault.load().optString("token")),"captcha/SMS response must not replace saved login session");
            check(START.equals(lookup.getMethod("getToken").invoke(p)),"P also preserves prior session");
            check(captured.get(1).contains("Content-Length: 0"),"SMS has empty request body");
            check(!captured.get(1).contains("Content-Type:"),"SMS has no JSON/form media type");
            check(captured.get(1).contains("User-Agent: okhttp/4.12.0"),"same library default User-Agent");
            check(!diagnostics.text().contains(TICKET)&&!diagnostics.text().contains(PASS)&&!diagnostics.text().contains(START),"diagnostics exclude synthetic credentials");
            output.putString("stream","PASS: "+checks+" offline SMS comparison checks; P actual method and C produce identical requests for synthetic input. No network or SMS.\n");
            resultCode=Activity.RESULT_OK;
        }catch(Throwable error){output.putString("stream","FAIL: "+error.getClass().getSimpleName()+": "+error.getMessage()+"\n");}
        finally{if(touched)vault.clear();}
        finish(resultCode,output);
    }
}
