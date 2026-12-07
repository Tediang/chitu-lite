package com.chitu.lite;

import android.app.*;
import android.content.Intent;
import android.os.*;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Replays stale callbacks into the actual Model/engine, without opening any GATT link. */
public final class GarageSessionInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private static Field field(Class<?> type,String name)throws Exception{Field f=type.getDeclaredField(name);f.setAccessible(true);return f;}
    private static Method method(Class<?> type,String name,Class<?>...args)throws Exception{Method m=type.getDeclaredMethod(name,args);m.setAccessible(true);return m;}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;Activity activity=null;
        try{
            if(!new Vault(getTargetContext()).load().optBoolean("qaGarageFixture"))throw new IllegalStateException("Synthetic multi-car fixture required");
            activity=startActivitySync(new Intent().setClassName("com.chitu.lite","com.chitu.lite.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Object model=field(MainActivity.class,"model").get(activity);Class<?> type=model.getClass();BleEngine engine=(BleEngine)field(type,"ble").get(model);
            Method select=method(type,"select",String.class);AtomicReference<Throwable> failure=new AtomicReference<>();
            long before=field(type,"selectionEpoch").getLong(model);runOnMainSync(()->{try{select.invoke(model,"qa:A");}catch(Throwable e){failure.set(e);}});check(before==field(type,"selectionEpoch").getLong(model),"entering current car does not disconnect it");
            runOnMainSync(()->{try{select.invoke(model,"qa:B");}catch(Throwable e){failure.set(e);}});if(failure.get()!=null)throw new IllegalStateException("Selection fixture failed",failure.get());
            check(field(type,"selectedKey").get(model).equals("qa:B")&&!field(type,"authenticated").getBoolean(model),"switch selects B and removes previous authentication");
            BleEngine.Listener listener=(BleEngine.Listener)field(BleEngine.class,"listener").get(engine);
            runOnMainSync(()->listener.changed("SYNTH_STALE_A",true,"qa:A"));
            check(!field(type,"authenticated").getBoolean(model),"A late authentication cannot enable B controls");
            Handler handler=(Handler)field(BleEngine.class,"h").get(engine);Protocol.Gate gate=(Protocol.Gate)field(BleEngine.class,"gate").get(engine);
            CountDownLatch mismatch=new CountDownLatch(1);AtomicReference<String> error=new AtomicReference<>();
            handler.post(()->{try{
                field(BleEngine.class,"vehicleKey").set(engine,"qa:A");gate.reset();gate.begin(Protocol.LOGIN);gate.complete(new Protocol.Decoder().accept(Protocol.frame(Protocol.LOGIN,new byte[]{0})).get(0),true);
                engine.command("qa:B",Protocol.CONTROL,new byte[]{1},true,(f,e)->{error.set(e);mismatch.countDown();});
            }catch(Throwable e){failure.set(e);mismatch.countDown();}});
            check(mismatch.await(3,TimeUnit.SECONDS)&&failure.get()==null&&error.get()!=null,"engine rejects B command while engine session belongs to A");
            check(gate.authenticated(),"mismatch rejected despite authenticated A, not merely missing authentication");
            CountDownLatch published=new CountDownLatch(1);
            runOnMainSync(()->{handler.post(()->{try{
                field(BleEngine.class,"vehicleKey").set(engine,"qa:B");method(BleEngine.class,"publish",String.class).invoke(engine,"SYNTH_OLD_GENERATION");
                Field generation=field(BleEngine.class,"generation");generation.setInt(engine,generation.getInt(engine)+1);
            }catch(Throwable e){failure.set(e);}finally{published.countDown();}});try{published.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            waitForIdleSync();check(failure.get()==null&&!field(type,"authenticated").getBoolean(model),"old generation callback cannot authenticate even same selected car");
            AtomicBoolean staleResult=new AtomicBoolean();
            runOnMainSync(()->{try{
                method(type,"command",int.class,byte[].class,boolean.class,BleEngine.Result.class).invoke(model,Protocol.CONTROL,new byte[]{1},true,(BleEngine.Result)(f,e)->staleResult.set(true));select.invoke(model,"qa:A");
            }catch(Throwable e){failure.set(e);}});
            CountDownLatch drained=new CountDownLatch(1);handler.post(drained::countDown);drained.await(3,TimeUnit.SECONDS);waitForIdleSync();
            check(failure.get()==null&&!staleResult.get()&&field(type,"selectedKey").get(model).equals("qa:A"),"previous selection command completion is fenced after switch");
            output.putString("stream","PASS: "+checks+" actual multi-car callback/session checks; no network or GATT opened.\n");code=Activity.RESULT_OK;
        }catch(Throwable e){output.putString("stream","FAIL: "+e.getClass().getSimpleName()+": "+e.getMessage()+"\n");}
        if(activity!=null){Activity target=activity;runOnMainSync(target::finish);}finish(code,output);
    }
}
