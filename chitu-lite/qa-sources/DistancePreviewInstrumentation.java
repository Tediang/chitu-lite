package com.chitu.lite.tests;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.widget.*;
import com.chitu.lite.DistanceControl;

/** Emulator-only display of the production widget, with synthetic data and no BLE. */
public final class DistancePreviewInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Activity activity=startActivitySync(new Intent().setClassName("com.chitu.lite","com.chitu.lite.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        runOnMainSync(()->{
            LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(32,64,32,32);box.setBackgroundColor(0xfff4f6fa);
            TextView title=new TextView(activity);title.setText("距离滑块界面预览\n模拟车辆回读 5，不连接车辆");title.setTextSize(20);title.setTextColor(0xff172033);box.addView(title);
            final DistanceControl[] ref=new DistanceControl[1];
            ref[0]=new DistanceControl(activity,0xff172033,0xff53627a,value->{ref[0].readValue(value);ref[0].showResult("仅模拟回读："+value+"，没有写入车辆");});
            box.addView(ref[0]);ref[0].readValue(5);activity.setContentView(box);
            new Handler(Looper.getMainLooper()).postDelayed(()->finish(Activity.RESULT_OK,new Bundle()),120000);
        });
    }
}
