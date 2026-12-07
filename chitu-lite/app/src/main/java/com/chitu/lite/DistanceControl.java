package com.chitu.lite;

import android.content.Context;
import android.view.View;
import android.widget.*;
import java.util.function.IntConsumer;

/** Same 0..30 integer range and direction as the official ECUV2 settings page. */
public final class DistanceControl extends LinearLayout {
    private final TextView current,selection,result;
    private final SeekBar slider;
    private final Button save;
    private Integer vehicleValue;
    private boolean busy;
    public DistanceControl(Context context,int ink,int muted,IntConsumer onSave){
        super(context);setOrientation(VERTICAL);
        current=label("车辆当前档位：读取中",15,ink);addView(current);
        selection=label("选择档位：—",15,ink);addView(selection);
        slider=new SeekBar(context);slider.setMin(0);slider.setMax(30);slider.setKeyProgressIncrement(1);
        slider.setContentDescription("感应距离档位，0 到 30，左近右远");
        addView(slider,new LayoutParams(-1,dp(48)));
        LinearLayout ends=new LinearLayout(context);
        ends.addView(label("0 · 近",14,muted),new LayoutParams(0,-2,1));
        TextView far=label("30 · 远",14,muted);far.setGravity(android.view.Gravity.END);ends.addView(far,new LayoutParams(0,-2,1));addView(ends);
        TextView help=label("沿用官方 App 的 0–30 档，数值越大，标注的感应距离越远；不是米数。拖动后点击保存才会写入车辆。",13,muted);
        LayoutParams gap=new LayoutParams(-1,-2);gap.topMargin=dp(8);addView(help,gap);
        save=new Button(context);save.setText("保存距离档位");save.setAllCaps(false);save.setMinHeight(dp(48));addView(save,new LayoutParams(-1,-2));
        result=label("",14,muted);result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);addView(result);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser){selection.setText("选择档位："+value+(vehicleValue!=null&&value!=vehicleValue?"（未保存）":""));update();}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        save.setOnClickListener(v->{if(vehicleValue!=null&&!busy&&valid(vehicleValue)&&slider.getProgress()!=vehicleValue){setBusy(true);onSave.accept(slider.getProgress());}});
        update();
    }
    private int dp(int value){return (int)(getResources().getDisplayMetrics().density*value+.5f);}
    private TextView label(String value,int size,int color){TextView t=new TextView(getContext());t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);return t;}
    private static boolean valid(int value){return value>=0&&value<=30;}
    private void update(){slider.setEnabled(!busy&&vehicleValue!=null&&valid(vehicleValue));save.setEnabled(slider.isEnabled()&&slider.getProgress()!=vehicleValue);}
    public void setBusy(boolean value){busy=value;if(value)result.setText("正在保存并回读车辆档位…");update();}
    public void showResult(String value){result.setText(value);}
    public void readValue(int value){
        busy=false;vehicleValue=value;result.setText("");
        if(valid(value)){
            current.setText("车辆当前档位："+value+"（回读）");slider.setProgress(value);
            selection.setText("选择档位："+value);
        }else{
            current.setText("车辆当前档位："+value+"（超出官方 0–30 范围，保留原值）");selection.setText("此值不在滑块范围内，未修改");
        }
        update();
    }
    public void readFailed(){busy=false;vehicleValue=null;current.setText("车辆当前档位：未知（读取未成功）");selection.setText("请重新打开设置读取，尚未确认保存结果");result.setText("");update();}
}
