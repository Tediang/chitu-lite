package com.chitu.lite;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    private Model model;
    private LinearLayout root,garageList,loginForm;
    private final ScrollView[] pages=new ScrollView[3];
    private final Button[] nav=new Button[3];
    private TextView vehicleName,vehicleMeta,vehicleCache,keyTarget,accountSummary,garageStatus,myStatus;
    private Button loginToggle,switchVehicle;
    private TextView phase,account,note,smsStatus;
    private EditText phone,sms;
    private Button connect,discover,unlock,lock,settings,sendCode,login,refresh,choose,exportKeyButton,importKeyButton;
    private static final int EXPORT_KEY=81,IMPORT_KEY=82;
    private final ArrayList<Button> accountButtons=new ArrayList<>();
    private Runnable permissionAction;
    private int ink,muted,card,bg,blue;
    private AlertDialog captchaDialog;
    private WebView captchaWeb;

    private interface Task { void run() throws Exception; }
    private static final class Model {
        final Vault vault;final VehicleStore garage;final CloudClient cloud;final Diagnostics log=new Diagnostics();
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final Handler ui=new Handler(Looper.getMainLooper());final BleEngine ble;
        Runnable listener;
        boolean networkBusy,vehicleBusy,authenticated,connecting;
        String bleState="未连接",message="登录核对车辆，或导入车主分享的蓝牙钥匙，再连接。";
        byte[] pendingExport;
        String exportName="赤兔蓝牙钥匙.chitukey",selectedKey="";
        long selectionEpoch;int page;boolean showLogin;
        String smsMessage="完成人机验证后请求短信；服务器返回成功不代表短信已送达。";
        long nextSmsAt;
        Model(Context app) throws Exception {
            vault=new Vault(app);garage=new VehicleStore(vault);selectedKey=garage.selected().optString("id");cloud=new CloudClient(vault,log);
            ble=new BleEngine(app,log,(state,auth,key)->{
                if(!key.equals(selectedKey))return;
                bleState=state;authenticated=auth;
                connecting=!auth&&Arrays.asList("正在连接车辆","已连接，正在读取服务","正在开启车辆回复","正在验证车辆授权","已发送，等待车辆确认","正在查找车辆").contains(state);
                changed();
            });
        }
        void changed(){if(listener!=null)listener.run();}
        void work(String label,Task task){work(label,task,null);}
        void work(String label,Task task,Runnable success){work(label,task,success,null);}
        void work(String label,Task task,Runnable success,java.util.function.Consumer<String> failed){
            if(networkBusy)return;networkBusy=true;message=label;changed();
            worker.execute(()->{
                String error=null;try{task.run();}catch(Exception e){error=safeError(e);}
                String failure=error;ui.post(()->{networkBusy=false;if(failure!=null){message=failure;log.add("操作失败："+failure);}changed();if(failure==null&&success!=null)success.run();else if(failure!=null&&failed!=null)failed.accept(failure);});
            });
        }
        void message(String text){ui.post(()->{message=text;changed();});}
        void smsMessage(String text){ui.post(()->{smsMessage=text;message=text;changed();});}
        void stopConnection(){selectionEpoch++;vehicleBusy=false;authenticated=false;connecting=false;bleState="未连接";ble.disconnect();}
        void adopt(String key){stopConnection();selectedKey=key;}
        void select(String key)throws Exception{if(key.equals(selectedKey)){changed();return;}garage.select(key);adopt(key);message="已切换车辆，请连接后操作";changed();}
        void command(int command,byte[] body,boolean common,BleEngine.Result result){
            String key=selectedKey;long scope=selectionEpoch;
            ble.command(key,command,body,common,(frame,error)->{if(scope==selectionEpoch&&key.equals(selectedKey))result.done(frame,error);});
        }
        void remember(JSONObject values){try{garage.settings(selectedKey,values);}catch(Exception e){log.add("本机设置快照未能保存");}}
        void control(int opcode,String success){
            if(vehicleBusy||!authenticated)return;vehicleBusy=true;message="正在等待车辆确认…";changed();
            command(Protocol.CONTROL,new byte[]{(byte)opcode},true,(frame,error)->{
                vehicleBusy=false;message=error==null?success:error;changed();if(error==null)ble.readStatus();
            });
        }
        void close(){listener=null;ble.close();worker.shutdownNow();}
    }
    static String safeError(Exception e){
        if(e instanceof java.net.UnknownHostException)return "网络不可用，请检查网络后重试";
        if(e instanceof java.net.SocketTimeoutException)return "网络请求超时，请稍后重试";
        String value=e.getMessage();if(value==null||value.isEmpty())return "操作未完成，请重试";
        value=value.replaceAll("\\b1[3-9][0-9]{9}\\b","[手机号]").replaceAll("eyJ[A-Za-z0-9_=.-]+","[令牌]");
        return value.length()>180?value.substring(0,180):value;
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        try{
            Object retained=getLastNonConfigurationInstance();model=retained instanceof Model?(Model)retained:new Model(getApplicationContext());
            palette();build();model.listener=this::refresh;refresh();
        }catch(Exception e){
            LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(32,64,32,32);
            TextView explanation=new TextView(this);explanation.setText("本地授权暂时无法读取。可以清除本 App 的本地授权后重新登录，官方 App 不受影响。");box.addView(explanation);
            Button reset=new Button(this);reset.setText("清除本地授权并重新开始");reset.setOnClickListener(v->{new Vault(this).clear();recreate();});box.addView(reset);setContentView(box);
        }
    }
    private void palette(){
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=Color.parseColor(dark?"#F1F5F9":"#172033");muted=Color.parseColor(dark?"#B9C4D5":"#53627A");
        card=Color.parseColor(dark?"#1E293B":"#FFFFFF");bg=Color.parseColor(dark?"#101827":"#F4F6FA");blue=Color.parseColor(dark?"#93B4FF":"#2563EB");
    }
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private GradientDrawable surface(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void add(LinearLayout parent,View view,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(view,p);}
    private LinearLayout section(String title){
        LinearLayout c=column();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(surface(card,22));
        TextView heading=text(title,18,ink);heading.setTypeface(null,Typeface.BOLD);c.addView(heading);add(root,c,16);return c;
    }
    private Button button(String label,boolean primary){
        Button b=new Button(this);b.setText(label);b.setTextSize(16);b.setAllCaps(false);b.setMinHeight(dp(54));b.setPadding(dp(14),dp(8),dp(14),dp(8));
        if(primary){
            int[][] states={new int[]{-android.R.attr.state_enabled},new int[]{}};
            b.setTextColor(new android.content.res.ColorStateList(states,new int[]{muted,Color.WHITE}));
            boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
            b.setBackgroundTintList(new android.content.res.ColorStateList(states,new int[]{Color.parseColor(dark?"#334155":"#E2E8F0"),Color.parseColor("#2563EB")}));
        }
        return b;
    }
    private EditText input(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setTextSize(17);e.setTextColor(ink);e.setHintTextColor(muted);e.setSingleLine(true);e.setInputType(type);e.setMinimumHeight(dp(52));e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);return e;}
    private void showPage(int page){model.page=page;refresh();pages[page].scrollTo(0,0);}
    private void openLogin(){model.showLogin=true;showPage(2);}
    private void pickKeyFile(){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),IMPORT_KEY);}
    private void build(){
        LinearLayout shell=column();shell.setBackgroundColor(bg);
        shell.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());shell.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        FrameLayout frame=new FrameLayout(this);shell.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<3;i++){pages[i]=new ScrollView(this);pages[i].setFillViewport(true);frame.addView(pages[i],new FrameLayout.LayoutParams(-1,-1));}
        root=column();root.setPadding(dp(20),dp(18),dp(20),dp(24));pages[0].addView(root);buildControl();
        root=column();root.setPadding(dp(20),dp(18),dp(20),dp(24));pages[1].addView(root);buildGarage();
        root=column();root.setPadding(dp(20),dp(18),dp(20),dp(24));pages[2].addView(root);buildMine();
        LinearLayout navigation=new LinearLayout(this);navigation.setPadding(dp(12),dp(6),dp(12),dp(6));navigation.setBackgroundColor(card);
        String[] labels={"控车","车辆","我的"};for(int i=0;i<3;i++){final int page=i;nav[i]=button(labels[i],false);navigation.addView(nav[i],new LinearLayout.LayoutParams(0,dp(56),1));nav[i].setOnClickListener(v->showPage(page));}
        shell.addView(navigation);setContentView(shell);
    }
    private void pageTitle(String title,String subtitle){TextView heading=text(title,28,ink);heading.setTypeface(null,Typeface.BOLD);root.addView(heading);add(root,text(subtitle,14,muted),5);}
    private void buildControl(){
        pageTitle("赤兔轻控","当前车辆，一眼掌握");
        LinearLayout current=section("当前车辆");vehicleName=text("还没有车辆",27,ink);vehicleName.setTypeface(null,Typeface.BOLD);add(current,vehicleName,12);
        vehicleMeta=text("",14,muted);add(current,vehicleMeta,5);switchVehicle=button("切换车辆",false);add(current,switchVehicle,8);switchVehicle.setOnClickListener(v->showPage(1));
        phase=text("未连接",18,blue);add(current,phase,14);connect=button("去添加车辆",true);add(current,connect,10);connect.setOnClickListener(v->primaryConnect());
        LinearLayout operations=new LinearLayout(this);unlock=button("解锁",true);lock=button("锁车",false);unlock.setTextSize(21);lock.setTextSize(21);
        LinearLayout.LayoutParams half=new LinearLayout.LayoutParams(0,dp(72),1);half.setMargins(0,0,dp(5),0);operations.addView(unlock,half);
        LinearLayout.LayoutParams half2=new LinearLayout.LayoutParams(0,dp(72),1);half2.setMargins(dp(5),0,0,0);operations.addView(lock,half2);add(root,operations,14);
        unlock.setOnClickListener(v->model.control(Protocol.DISARM,"当前车辆已确认解锁"));lock.setOnClickListener(v->model.control(Protocol.ARM,"当前车辆已确认锁车"));
        LinearLayout options=section("车辆设置");settings=button("感应、距离与提示音",false);add(options,settings,8);settings.setOnClickListener(v->showSettings());vehicleCache=text("连接后读取车辆设置",13,muted);add(options,vehicleCache,5);
        note=text("",14,muted);note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(root,note,14);
        LinearLayout extra=new LinearLayout(this);Button disconnect=button("断开",false);discover=button("重新查找",false);extra.addView(disconnect,new LinearLayout.LayoutParams(0,-2,1));extra.addView(discover,new LinearLayout.LayoutParams(0,-2,1));add(root,extra,4);
        disconnect.setOnClickListener(v->{model.stopConnection();model.message="已断开应用连接，车辆与系统的感应配对保留";refresh();});discover.setOnClickListener(v->connect(true));
    }
    private void buildGarage(){
        pageTitle("我的车辆","每辆车独立保存钥匙与设置");
        garageStatus=text("",14,muted);garageStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(root,garageStatus,10);
        refresh=button("登录账号添加车辆",true);add(root,refresh,18);refresh.setOnClickListener(v->{try{if(model.vault.load().optString("token").isBlank())openLogin();else chooseVehicle();}catch(Exception e){model.message(safeError(e));}});
        Button imported=button("导入分享钥匙",false);add(root,imported,4);imported.setOnClickListener(v->pickKeyFile());accountButtons.add(imported);
        add(root,text("下载授权会切换官方账号的当前车辆；已保存的钥匙可离线切换使用。",13,muted),9);
        garageList=column();add(root,garageList,8);
    }
    private void buildMine(){
        pageTitle("我的","账号、钥匙与帮助");
        myStatus=text("",14,muted);myStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(root,myStatus,10);
        LinearLayout auth=section("台铃账号");accountSummary=text("未登录",16,ink);add(auth,accountSummary,10);
        loginToggle=button("手机号登录",false);add(auth,loginToggle,6);loginToggle.setOnClickListener(v->{model.showLogin=!model.showLogin;refresh();});
        loginForm=column();add(auth,loginForm,4);add(loginForm,text("手机号",14,ink),6);phone=input("台铃账号手机号",InputType.TYPE_CLASS_PHONE);add(loginForm,phone,0);
        sendCode=button("验证并获取短信验证码",false);add(loginForm,sendCode,8);sendCode.setOnClickListener(v->startCaptcha());accountButtons.add(sendCode);
        smsStatus=text("",14,muted);smsStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(loginForm,smsStatus,5);
        add(loginForm,text("短信验证码",14,ink),10);sms=input("输入验证码",InputType.TYPE_CLASS_NUMBER);sms.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});add(loginForm,sms,0);
        login=button("登录并同步车辆",true);add(loginForm,login,10);login.setOnClickListener(v->login());accountButtons.add(login);
        choose=button("同步账号车辆",false);add(auth,choose,6);choose.setOnClickListener(v->chooseVehicle());
        LinearLayout keys=section("蓝牙钥匙");keyTarget=text("先选择一辆车",14,muted);add(keys,keyTarget,9);
        exportKeyButton=button("分享当前车辆钥匙",false);add(keys,exportKeyButton,5);exportKeyButton.setOnClickListener(v->askKeyPassword(true,null));
        importKeyButton=button("导入车主分享的钥匙",false);add(keys,importKeyButton,4);importKeyButton.setOnClickListener(v->pickKeyFile());
        add(keys,text("文件加密，不含账号登录令牌。分享的是车辆权限副本，无法单独撤销。",13,muted),6);
        LinearLayout help=section("帮助与本机数据");account=text("",13,muted);add(help,account,8);
        Button logs=button("查看连接记录",false);add(help,logs,6);logs.setOnClickListener(v->showLogs());
        Button clear=button("清空本机车辆与登录",false);add(help,clear,5);clear.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("清空本机数据？").setMessage("清除本 App 保存的全部车辆、钥匙与账号登录。不会解绑车辆，也不会移除手机系统配对。").setNegativeButton("取消",null).setPositiveButton("清空",(d,w)->{
            model.stopConnection();model.work("正在清除本机数据…",()->{model.cloud.clearLocalSession();new VehicleStore(model.vault);model.message("本机数据已清除");});
        }).show());add(root,text("0.2.0 · 赤兔多车版",12,muted),20);
    }
    private void primaryConnect(){
        try{JSONObject car=model.garage.selected();if(car.length()==0){showPage(1);return;}if(!VehicleStore.authorized(car)){prepareVehicle(car);return;}connect(false);}
        catch(Exception e){model.message(safeError(e));}
    }
    private boolean idle(){return !model.networkBusy&&!model.vehicleBusy&&!model.connecting;}
    private void refresh(){
        if(isDestroyed()||model==null||phase==null)return;
        try{
            JSONObject saved=model.garage.snapshot();JSONObject car=VehicleStore.find(saved,saved.optString("selectedVehicle"));if(car==null)car=new JSONObject();
            String key=car.optString("id");if(!key.equals(model.selectedKey))model.adopt(key);
            switchVehicle.setVisibility(saved.optJSONArray("vehicles")!=null&&saved.getJSONArray("vehicles").length()>1?View.VISIBLE:View.GONE);
            boolean authorized=VehicleStore.authorized(car),logged=!saved.optString("token").isBlank()&&!saved.optString("uid").isBlank();
            boolean blocked=car.optInt("modelType",-1)>=0&&car.optInt("modelType",-1)!=8;
            vehicleName.setText(car.length()==0?"还没有车辆":VehicleStore.label(car));
            vehicleMeta.setText(car.length()==0?"登录同步已绑定车辆，或导入分享钥匙":"尾号 "+VehicleStore.tail(car)+" · "+(authorized?("import".equals(car.optString("source"))?"导入钥匙":"钥匙已保存"):blocked?"暂不支持此协议":"待核对授权"));
            phase.setText(car.length()==0?"添加车辆后即可使用":model.authenticated?"已连接 · 已验证":model.bleState);
            connect.setEnabled(idle()&&!blocked);connect.setText(car.length()==0?"去添加车辆":!authorized?"下载授权并使用":model.authenticated?"重新连接":"连接车辆");
            unlock.setEnabled(model.authenticated&&idle());lock.setEnabled(unlock.isEnabled());settings.setEnabled(unlock.isEnabled());discover.setEnabled(authorized&&idle());
            note.setText(model.message);garageStatus.setText(model.message);myStatus.setText(model.message);JSONObject cache=car.optJSONObject("settings");
            vehicleCache.setText(cache==null?"连接后读取车辆设置":"上次读取：感应"+(cache.has("proximity")?(cache.optInt("proximity")==1?"开启":"关闭"):"未知")+(cache.has("distance")?" · 距离 "+cache.optInt("distance")+" 档":""));
            accountSummary.setText(logged?"账号已登录，可同步已绑定车辆":"未登录；导入钥匙也可直接使用");loginToggle.setText(model.showLogin?"收起登录":logged?"重新登录":"手机号登录");loginForm.setVisibility(model.showLogin?View.VISIBLE:View.GONE);
            account.setText("仅支持赤兔及已核对的 ECUV2 蓝牙协议。自动感应需各车与手机分别配对。");keyTarget.setText(car.length()==0?"先在“车辆”中选择一辆车":"当前车辆："+VehicleStore.label(car)+" · 尾号 "+VehicleStore.tail(car));
            smsStatus.setText(model.smsMessage);for(Button button:accountButtons)button.setEnabled(idle());phone.setEnabled(!model.networkBusy);sms.setEnabled(!model.networkBusy);choose.setEnabled(logged&&idle());refresh.setEnabled(idle());refresh.setText(logged?"同步账号车辆":"登录账号添加车辆");loginToggle.setEnabled(idle());
            exportKeyButton.setEnabled(authorized&&idle());importKeyButton.setEnabled(idle());
            for(int i=0;i<3;i++){pages[i].setVisibility(i==model.page?View.VISIBLE:View.GONE);nav[i].setSelected(i==model.page);nav[i].setTextColor(i==model.page?blue:muted);nav[i].setTypeface(null,i==model.page?Typeface.BOLD:Typeface.NORMAL);nav[i].setBackground(surface(i==model.page?(bg):card,14));nav[i].setContentDescription(new String[]{"控车","车辆","我的"}[i]+(i==model.page?"，当前页面":""));}
            if(model.page==1)renderGarage(saved,logged);
        }catch(Exception e){note.setText("本地车辆数据暂时无法读取，请到“我的”查看记录");}
    }
    private void renderGarage(JSONObject saved,boolean logged)throws Exception{
        garageList.removeAllViews();JSONArray list=saved.optJSONArray("vehicles");if(list==null||list.length()==0){TextView empty=text("还没有车辆\n登录后同步账号已有车辆，或导入车主分享的钥匙。",16,muted);empty.setPadding(dp(8),dp(30),dp(8),dp(30));garageList.addView(empty);return;}
        for(int i=0;i<list.length();i++){
            JSONObject car=list.getJSONObject(i);String id=car.getString("id");boolean authorized=VehicleStore.authorized(car),selected=id.equals(model.selectedKey),blocked=car.optInt("modelType",-1)>=0&&car.optInt("modelType",-1)!=8;
            LinearLayout tile=column();tile.setPadding(dp(18),dp(17),dp(18),dp(15));GradientDrawable shape=surface(card,18);if(selected)shape.setStroke(dp(2),blue);tile.setBackground(shape);add(garageList,tile,12);
            TextView name=text(VehicleStore.label(car)+(selected?" · 当前":""),19,ink);name.setTypeface(null,Typeface.BOLD);tile.addView(name);
            add(tile,text((car.optString("carName").isBlank()?"车型待确认":car.optString("carName"))+" · 尾号 "+VehicleStore.tail(car),13,muted),4);
            add(tile,text(authorized?"钥匙已保存，可离线使用":blocked?"此蓝牙协议暂不支持":car.optBoolean("chituConfirmed")?"待下载蓝牙授权":"请确认是否为赤兔车型",14,authorized?blue:muted),9);
            LinearLayout actions=new LinearLayout(this);add(tile,actions,9);
            Button use=button(authorized?(selected?"进入控车":"切换到此车"):"下载授权并使用",true);use.setContentDescription("使用："+VehicleStore.label(car));use.setEnabled(idle()&&!blocked);actions.addView(use,new LinearLayout.LayoutParams(0,dp(54),1));use.setOnClickListener(v->{if(authorized){try{model.select(id);showPage(0);}catch(Exception e){model.message(safeError(e));}}else prepareVehicle(car);});
            Button manage=button("管理",false);manage.setContentDescription("管理："+VehicleStore.label(car));manage.setEnabled(idle());LinearLayout.LayoutParams small=new LinearLayout.LayoutParams(dp(78),dp(54));small.leftMargin=dp(6);actions.addView(manage,small);manage.setOnClickListener(v->manageVehicle(car,logged));
        }
    }
    private void prepareVehicle(JSONObject car){
        try{
            if(model.vault.load().optString("token").isBlank()){openLogin();return;}
            if(car.optString("carId").isBlank()){model.message("请先同步账号车辆，再核对授权");showPage(1);return;}
            boolean known=car.optBoolean("chituConfirmed")||VehicleStore.isChitu(car);
            Runnable fetch=()->{model.stopConnection();String id=car.optString("id");model.work("正在核对 "+VehicleStore.label(car)+" 的授权…",()->model.cloud.verifyVehicle(id,true),()->{model.message="车辆授权已分别保存，可离线连接";showPage(0);});};
            if(!known)new AlertDialog.Builder(this).setTitle("确认这辆车是赤兔？").setMessage("服务端车型名称不足以确认。请核对车辆实物确为赤兔；下载时还会检查蓝牙协议和车辆编号。此操作会切换官方账号当前车辆。").setNegativeButton("取消",null).setPositiveButton("确认是赤兔",(d,w)->fetch.run()).show();else fetch.run();
        }catch(Exception e){model.message(safeError(e));}
    }
    private void manageVehicle(JSONObject car,boolean logged){
        java.util.ArrayList<String> actions=new java.util.ArrayList<>();actions.add("修改备注");if(VehicleStore.authorized(car))actions.add("分享钥匙");if(logged&&!car.optString("carId").isBlank())actions.add("重新下载授权");actions.add("移出本机");
        new AlertDialog.Builder(this).setTitle(VehicleStore.label(car)+" · "+VehicleStore.tail(car)).setItems(actions.toArray(new String[0]),(d,which)->{
            String action=actions.get(which),id=car.optString("id");
            if(action.equals("修改备注")){EditText name=input("车辆备注",InputType.TYPE_CLASS_TEXT);name.setText(VehicleStore.label(car));new AlertDialog.Builder(this).setTitle("车辆备注").setView(name).setNegativeButton("取消",null).setPositiveButton("保存",(dd,w)->{try{model.garage.rename(id,name.getText().toString());refresh();}catch(Exception e){model.message(safeError(e));}}).show();}
            else if(action.equals("分享钥匙")){try{model.select(id);askKeyPassword(true,null);}catch(Exception e){model.message(safeError(e));}}
            else if(action.equals("重新下载授权"))prepareVehicle(car);
            else new AlertDialog.Builder(this).setTitle("移出 "+VehicleStore.label(car)+"？").setMessage("只删除本机保存的车辆和钥匙，不会解绑账号或移除系统配对。同步账号时可能再次出现。").setNegativeButton("取消",null).setPositiveButton("移出",(dd,w)->{try{if(id.equals(model.selectedKey))model.stopConnection();model.garage.remove(id);refresh();}catch(Exception e){model.message(safeError(e));}}).show();
        }).setNegativeButton("关闭",null).show();
    }
    private void connect(boolean scan){
        if(model.networkBusy||model.connecting)return;
        permissionAction=()->{
            try{
                JSONObject car=model.garage.selected();if(!VehicleStore.authorized(car))throw new IllegalStateException("请先下载或导入当前车辆的钥匙");
                model.selectionEpoch++;model.authenticated=false;model.connecting=true;VehicleIdentity target=new VehicleIdentity(car.getString("mac"));
                if(scan)model.ble.discover(car.getString("id"),target,car.getString("password"),car.getString("uid"));else model.ble.connect(car.getString("id"),target,car.getString("password"),car.getString("uid"));refresh();
            }catch(Exception e){model.message(safeError(e));}
        };
        if(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN},41);
        }else{permissionAction.run();permissionAction=null;}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request!=41)return;
        Runnable action=permissionAction;permissionAction=null;
        if(results.length==2&&results[0]==PackageManager.PERMISSION_GRANTED&&results[1]==PackageManager.PERMISSION_GRANTED){if(action!=null)action.run();}
        else model.message("需要附近设备权限才能连接赤兔，可在系统应用权限中开启");
    }
    private boolean phoneValid(String value){if(!value.matches("1[3-9][0-9]{9}")){phone.setError("请输入有效的手机号");phone.requestFocus();model.message("请输入有效的手机号");return false;}return true;}
    private char[] passwordChars(EditText field){char[] value=new char[field.length()];field.getText().getChars(0,value.length,value,0);return value;}
    private void askKeyPassword(boolean exporting,byte[] file){
        if(model.networkBusy)return;
        LinearLayout box=column();box.setPadding(dp(20),dp(10),dp(20),dp(10));
        add(box,text(exporting?"设置分享密码（10–128 个字符）。导出文件只含蓝牙授权，不含手机号或云端登录令牌。文件和密码建议分开发送。":"输入车主提供的分享密码；导入过程不需要手机号或短信验证码。",14,muted),0);
        EditText secret=input("分享密码",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);add(box,text("分享密码",14,ink),10);add(box,secret,0);
        secret.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        EditText confirmation=exporting?input("再次输入分享密码",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD):null;
        if(confirmation!=null){confirmation.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});add(box,text("确认密码",14,ink),8);add(box,confirmation,0);}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(exporting?"分享："+vehicleName.getText():"解密导入蓝牙钥匙").setView(box).setNegativeButton("取消",null).setPositiveButton(exporting?"选择保存位置":"解密",null).create();
        dialog.setOnDismissListener(d->{secret.setText("");if(confirmation!=null)confirmation.setText("");});
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            char[] password=passwordChars(secret);
            try{KeyEnvelope.checkPassword(password);}catch(Exception e){Arrays.fill(password,'\0');secret.setError(e.getMessage());return;}
            if(confirmation!=null){char[] repeated=passwordChars(confirmation);boolean same=Arrays.equals(password,repeated);Arrays.fill(repeated,'\0');if(!same){Arrays.fill(password,'\0');confirmation.setError("两次密码不一致");return;}}
            dialog.dismiss();
            final JSONObject[] imported=new JSONObject[1];
            model.work(exporting?"正在加密蓝牙钥匙…":"正在解密并核对钥匙…",()->{
                try{
                    if(exporting){
                        JSONObject selected=model.garage.selected();model.pendingExport=KeyTransfer.exportKey(selected,password);model.exportName="赤兔蓝牙钥匙-"+VehicleStore.tail(selected)+".chitukey";
                    }else{
                        imported[0]=KeyTransfer.importKey(file,password);
                    }
                }finally{Arrays.fill(password,'\0');}
            },()->{
                if(isDestroyed())return;
                if(exporting)startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,model.exportName),EXPORT_KEY);
                else confirmKeyImport(imported[0]);
            },error->{if(!isDestroyed())new AlertDialog.Builder(this).setTitle("钥匙操作未完成").setMessage(error).setNegativeButton("关闭",null).setPositiveButton("重试",(d,w)->askKeyPassword(exporting,file)).show();});
        });
    }
    private void confirmKeyImport(JSONObject imported){
        new AlertDialog.Builder(this).setTitle("添加这辆赤兔的钥匙？").setMessage(VehicleStore.label(imported)+" · 尾号 "+VehicleStore.tail(imported)+"。将添加到本机车辆；同车钥匙会更新，其他车辆和账号登录保留。导入后仍需连接车辆验证。").setNegativeButton("取消",null)
            .setPositiveButton("添加",(d,w)->{
                model.stopConnection();model.work("正在保存导入钥匙…",()->model.garage.addImported(imported),()->{model.message="钥匙已添加，请靠近车辆后连接";showPage(0);});
            }).show();
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT_KEY&&request!=IMPORT_KEY)return;
        if(result!=RESULT_OK||data==null||data.getData()==null){if(request==EXPORT_KEY)model.pendingExport=null;model.message("已取消钥匙文件操作");return;}
        android.net.Uri uri=data.getData();
        if(request==EXPORT_KEY){
            byte[] file=model.pendingExport;model.pendingExport=null;
            if(file==null){model.message("待导出的钥匙已清除，请重新导出");return;}
            model.work("正在保存加密钥匙文件…",()->{
                try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new java.io.IOException("无法写入钥匙文件");out.write(file);}
                model.message("加密钥匙已导出。请把文件和分享密码交给你信任的朋友");
                model.ui.post(()->{if(isDestroyed())return;Intent share=new Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);share.setClipData(ClipData.newUri(getContentResolver(),"加密蓝牙钥匙",uri));startActivity(Intent.createChooser(share,"分享加密钥匙文件"));});
            });
        }else{
            final byte[][] pending=new byte[1][];
            model.work("正在读取加密钥匙文件…",()->{
                byte[] file;
                try(java.io.InputStream in=getContentResolver().openInputStream(uri);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                    if(in==null)throw new java.io.IOException("无法读取钥匙文件");byte[] chunk=new byte[1024];int count;
                    while((count=in.read(chunk))!=-1){if(out.size()+count>KeyEnvelope.MAX_FILE_BYTES)throw new IllegalArgumentException("钥匙文件过大，不是支持的格式");out.write(chunk,0,count);}file=out.toByteArray();
                }
                pending[0]=file;
            },()->{if(!isDestroyed())askKeyPassword(false,pending[0]);});
        }
    }
    private void login(){
        String number=phone.getText().toString().trim(),code=sms.getText().toString().trim();if(!phoneValid(number))return;
        if(!code.matches("[0-9]{4,8}")){sms.setError("请输入短信验证码");sms.requestFocus();return;}
        model.stopConnection();model.work("正在登录并同步账号车辆…",()->{model.cloud.login(number,code,model.vault.deviceId());model.cloud.syncVehicles();},()->{
            sms.setText("");model.showLogin=false;model.message="车辆列表已同步，请选择车辆下载授权";showPage(1);
        });
    }
    private void startCaptcha(){
        String number=phone.getText().toString().trim();if(!phoneValid(number))return;
        long remaining=model.nextSmsAt-SystemClock.elapsedRealtime();
        if(remaining>0){model.smsMessage("请求间隔至少 60 秒，请再等 "+((remaining+999)/1000)+" 秒。未收到时也请检查拦截短信。");return;}
        model.smsMessage("请完成人机验证，完成后会显示短信接口的返回结果。");
        AtomicBoolean handled=new AtomicBoolean();WebView web=new WebView(this);captchaWeb=web;
        WebSettings ws=web.getSettings();ws.setJavaScriptEnabled(true);ws.setDomStorageEnabled(true);ws.setAllowFileAccess(false);ws.setAllowContentAccess(false);ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        ws.setUseWideViewPort(true);ws.setLoadWithOverviewMode(true);
        final String page="https://www.tailgdd.com/document/appCode.html";
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){return request.isForMainFrame()&&!page.equals(request.getUrl().toString());}
            @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame())model.smsMessage("验证页加载失败，请检查网络后重试");}
        });
        Object bridge=new Object(){
            @JavascriptInterface public void setSmsInfo(String json){
                if(json==null||json.length()>16384)return;
                runOnUiThread(()->{
                    if(isDestroyed()||captchaWeb!=web||!page.equals(web.getUrl())||handled.get())return;
                    try{
                        JSONObject res=new JSONObject(json);String ticket=res.getString("ticket"),randstr=res.getString("randstr");
                        if(ticket.isEmpty()||randstr.isEmpty())throw new IllegalArgumentException("验证结果为空");
                        if(!handled.compareAndSet(false,true))return;
                        model.log.add("已接收到人机验证回调（不记录验证凭据）");
                        dismissCaptcha();model.smsMessage("验证已完成，正在请求短信…");
                        model.nextSmsAt=SystemClock.elapsedRealtime()+60000;
                        model.work("验证已完成，正在请求短信…",()->{
                            try{model.cloud.sendCode(number,ticket,randstr);model.smsMessage("短信接口返回成功。请查看短信和拦截箱；若仍未收到，当前尚未确认送达原因。");}
                            catch(Exception e){model.smsMessage("短信请求未完成："+safeError(e));throw e;}
                        });
                    }catch(Exception e){model.smsMessage("验证结果不完整，请重试");}
                });
            }
            @JavascriptInterface public void setError(String error){runOnUiThread(()->model.smsMessage("人机验证未完成，请关闭后重试"));}
            @JavascriptInterface public String getDeviceId(){return model.vault.deviceId();}
            @JavascriptInterface public String getAppLoginToken(){return "";}
        };
        web.addJavascriptInterface(bridge,"tailgAppJsInterface");
        captchaDialog=new AlertDialog.Builder(this).setTitle("完成验证后发送短信").setView(web).setNegativeButton("取消",(d,w)->dismissCaptcha()).create();
        captchaDialog.setOnDismissListener(d->{if(captchaWeb==web){web.removeJavascriptInterface("tailgAppJsInterface");web.stopLoading();web.destroy();captchaWeb=null;captchaDialog=null;}});
        captchaDialog.show();captchaDialog.getWindow().setLayout(-1,dp(490));web.loadUrl(page);
    }
    private void dismissCaptcha(){if(captchaDialog!=null)captchaDialog.dismiss();}
    private void chooseVehicle(){
        model.work("正在同步账号已绑定车辆…",()->model.cloud.syncVehicles(),()->{model.message="账号车辆已同步，钥匙按车辆分别保存";showPage(1);});
    }
    private void showSettings(){
        if(!model.authenticated)return;
        final long scope=model.selectionEpoch;
        LinearLayout box=column();box.setPadding(dp(20),dp(12),dp(20),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(box);
        TextView feedback=text("正在读取车辆设置…",14,muted);box.addView(feedback);
        TextView sensingState=text("当前感应：读取中",16,ink);add(box,sensingState,10);
        TextView hidState=text("车辆 HID：读取中",14,muted);add(box,hidState,6);
        TextView bondState=text("手机系统配对：读取中",14,muted);add(box,bondState,6);
        Button auto=button("读取感应状态中…",false);auto.setEnabled(false);add(box,auto,12);
        TextView distanceLabel=text("感应距离档位",15,ink);add(box,distanceLabel,16);
        final DistanceControl[] distanceRef=new DistanceControl[1];
        DistanceControl distance=new DistanceControl(this,ink,muted,value->{
            model.command(SettingsSpec.DIST_SET,new byte[]{(byte)value},true,(f,e)->{
                if(distanceRef[0].getWindowToken()==null||scope!=model.selectionEpoch)return;
                if(e!=null){distanceRef[0].setBusy(false);distanceRef[0].showResult(e);return;}
                model.command(SettingsSpec.DIST_GET,new byte[0],false,(read,error)->{
                    if(distanceRef[0].getWindowToken()==null||scope!=model.selectionEpoch)return;
                    if(error!=null||read.body.length!=1){distanceRef[0].readFailed();return;}
                    int actual=read.body[0]&255;distanceRef[0].readValue(actual);rememberSetting("distance",actual);
                    distanceRef[0].showResult(actual==value?"距离档位已保存并回读确认："+actual:"距离未按所选值保存，车辆回读为："+actual);
                });
            });
        });distanceRef[0]=distance;add(box,distance,4);
        EditText lockVolume=input("锁车提示音当前档位",InputType.TYPE_CLASS_NUMBER),unlockVolume=input("解锁提示音当前档位",InputType.TYPE_CLASS_NUMBER);
        add(box,text("锁车提示音",15,ink),16);add(box,lockVolume,0);add(box,text("解锁提示音",15,ink),12);add(box,unlockVolume,0);
        lockVolume.setEnabled(false);unlockVolume.setEnabled(false);
        Button setSound=button("保存提示音",false);setSound.setEnabled(false);add(box,setSound,8);
        add(box,text("0 表示关闭。先保留原值，再按车辆返回的档位小幅调整。",13,muted),8);
        Button pair=button("检查 / 完成系统配对",false);add(box,pair,12);pair.setOnClickListener(v->model.ble.pair());
        add(box,text("只修改当前车辆的设置。各车感应独立，切换车辆不会关闭其他已配对车辆的感应。",13,muted),8);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(vehicleName.getText()+" · 车辆设置").setView(scroll).setNegativeButton("关闭",null).create();dialog.show();dialog.setOnDismissListener(d->refresh());
        final boolean[] on={false};final int[] hid={-1};final boolean[] supported={false,false};
        Runnable readSensing=()->{
        auto.setEnabled(false);sensingState.setText("当前感应：读取中");
        model.ble.bondStatus(value->{if(dialog.isShowing()&&scope==model.selectionEpoch)bondState.setText(value);});
        model.command(SettingsSpec.PROX_GET,new byte[0],false,(f,e)->{
            if(!dialog.isShowing()||scope!=model.selectionEpoch)return;if(e!=null||f.body.length!=1||(f.body[0]&255)>1){sensingState.setText("当前感应：未知（读取未成功）");feedback.setText(e==null?"感应设置数据不匹配":e);return;}
            on[0]=f.body[0]!=0;rememberSetting("proximity",f.body[0]&255);sensingState.setText(on[0]?"当前感应：开启（车辆回读）":"当前感应：关闭（车辆回读）");auto.setText(on[0]?"关闭自动感应":"开启自动感应");auto.setEnabled(true);feedback.setText("已读取车辆实际设置；感应效果仍需在车旁确认");
        });
        model.command(SettingsSpec.HID_GET,new byte[0],false,(f,e)->{
            if(!dialog.isShowing()||scope!=model.selectionEpoch)return;
            if(e!=null||f.body.length!=1){hid[0]=-1;hidState.setText("车辆 HID：未能读取");return;}
            hid[0]=f.body[0]&255;rememberSetting("hid",hid[0]);hidState.setText("车辆 HID："+(hid[0]==0?"关闭":hid[0]==1?"开启":hid[0]==2?"开启并自动锁车":"未知值 "+hid[0]));
        });};
        readSensing.run();
        Button reread=button("重新读取感应状态",false);add(box,reread,8);reread.setOnClickListener(v->readSensing.run());
        auto.setOnClickListener(v->{
            boolean enable=!on[0];auto.setEnabled(false);
            model.command(SettingsSpec.PROX_SET,new byte[]{(byte)(enable?SettingsSpec.OPEN:SettingsSpec.CLOSE)},true,(f,e)->{
                if(!dialog.isShowing()||scope!=model.selectionEpoch)return;auto.setEnabled(true);
                if(e!=null){feedback.setText(e);return;}feedback.setText("车辆确认设置，正在回读实际状态");readSensing.run();
                if(enable&&hid[0]==0){
                    new AlertDialog.Builder(this).setTitle("完成系统感应配对？").setMessage("车辆尚未开启 HID 感应。开启后将显示手机系统配对窗口，保留已有配对。").setNegativeButton("稍后",null)
                        .setPositiveButton("开启并配对",(d,w)->model.command(SettingsSpec.HID_SET,new byte[]{1},true,(ff,ee)->{if(ee==null){model.ble.pair();readSensing.run();}else feedback.setText(ee);})).show();
                }
            });
        });
        model.command(SettingsSpec.DIST_GET,new byte[0],false,(f,e)->{
            if(!dialog.isShowing()||scope!=model.selectionEpoch)return;if(e!=null||f.body.length!=1){distance.readFailed();feedback.setText(e==null?"距离设置数据不匹配":e);return;}
            distance.readValue(f.body[0]&255);rememberSetting("distance",f.body[0]&255);
        });
        model.command(SettingsSpec.SOUND_GET,new byte[]{1,3},false,(f,e)->{
            if(!dialog.isShowing()||scope!=model.selectionEpoch)return;if(e!=null||f.body.length%2!=0){feedback.setText(e==null?"声音设置数据不匹配":e);return;}
            for(int i=0;i<f.body.length;i+=2){int index=f.body[i]&255,volume=f.body[i+1]&255;
                if(index==1){rememberSetting("lockSound",volume);lockVolume.setText(Integer.toString(volume));lockVolume.setEnabled(true);supported[0]=true;}
                if(index==3){rememberSetting("unlockSound",volume);unlockVolume.setText(Integer.toString(volume));unlockVolume.setEnabled(true);supported[1]=true;}}
            setSound.setEnabled(supported[0]||supported[1]);
        });
        setSound.setOnClickListener(v->{
            java.io.ByteArrayOutputStream body=new java.io.ByteArrayOutputStream();
            if(supported[0]){Integer val=byteInput(lockVolume);if(val==null)return;body.write(1);body.write(val);}
            if(supported[1]){Integer val=byteInput(unlockVolume);if(val==null)return;body.write(3);body.write(val);}
            setSound.setEnabled(false);model.command(SettingsSpec.SOUND_SET,body.toByteArray(),true,(f,e)->{if(!dialog.isShowing()||scope!=model.selectionEpoch)return;setSound.setEnabled(true);feedback.setText(e==null?"车辆已确认提示音设置":e);});
        });
    }
    private void rememberSetting(String key,int value){try{model.remember(new JSONObject().put(key,value));}catch(Exception ignored){}}
    private Integer byteInput(EditText field){try{int value=Integer.parseInt(field.getText().toString());if(value>=0&&value<=255)return value;}catch(Exception ignored){}field.setError("请输入 0–255 的车辆档位");return null;}
    private void showLogs(){
        TextView logs=text(model.log.text(),12,ink);logs.setTextIsSelectable(true);logs.setPadding(dp(18),dp(12),dp(18),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(logs);
        new AlertDialog.Builder(this).setTitle("连接记录（不含密码和令牌）").setView(scroll).setNegativeButton("关闭",null).setPositiveButton("导出记录",(d,w)->{
            Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT,"赤兔轻控连接记录").putExtra(Intent.EXTRA_TEXT,model.log.text());startActivity(Intent.createChooser(intent,"导出连接记录"));
        }).show();
    }
    @Override public Object onRetainNonConfigurationInstance(){return model;}
    @Override public void onDestroy(){dismissCaptcha();if(model!=null){model.listener=null;if(!isChangingConfigurations())model.close();}super.onDestroy();}
}
