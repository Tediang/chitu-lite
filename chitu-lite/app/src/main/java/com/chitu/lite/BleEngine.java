package com.chitu.lite;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.*;
import java.util.*;

/** Single-threaded GATT state machine. No bind command, no automatic write retry. */
public final class BleEngine {
    private static UUID uuid(String shortId){return UUID.fromString("0000"+shortId+"-0000-1000-8000-00805f9b34fb");}
    private static final UUID SERVICE=uuid("feb0"), WRITE=uuid("feb1"), REPLY=uuid("feb2"), STATUS=uuid("feb3"), CCCD=uuid("2902");
    public interface Listener { void changed(String state,boolean authenticated,String vehicleKey); }
    public interface Result { void done(Protocol.Frame frame,String error); }
    private final Context app;
    private final Diagnostics log;
    private final Listener listener;
    private final HandlerThread thread=new HandlerThread("chitu-ble");
    private final Handler h,ui=new Handler(Looper.getMainLooper());
    private final Protocol.Gate gate=new Protocol.Gate();
    private final Protocol.Decoder decoder=new Protocol.Decoder();
    private final ArrayDeque<Job> queue=new ArrayDeque<>();
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write,status;
    private BluetoothLeScanner scanner;
    private ScanCallback scan;
    private Job active;
    private Runnable deadline;
    private volatile int generation;
    private String vehicleKey="";
    private VehicleIdentity identity;
    private boolean ready,closed;
    private String password,uid;
    private String state="未连接";
    private static final class Job {
        final int command;final byte[] data;final boolean common;final Result result;
        final GattCompletion completion=new GattCompletion();
        Protocol.Frame reply;String error;
        Job(int command,byte[] data,boolean common,Result result){this.command=command;this.data=data;this.common=common;this.result=result;}
    }
    public BleEngine(Context app,Diagnostics log,Listener listener){this.app=app;this.log=log;this.listener=listener;thread.start();h=new Handler(thread.getLooper());}
    private void publish(String value){state=value;log.add(value);boolean auth=gate.authenticated();String key=vehicleKey;int epoch=generation;ui.post(()->{if(epoch==generation&&!closed)listener.changed(value,auth,key);});}
    private void timer(long millis,Runnable action){cancelTimer();deadline=action;h.postDelayed(deadline,millis);}
    private void cancelTimer(){if(deadline!=null)h.removeCallbacks(deadline);deadline=null;}
    private boolean live(int gen,BluetoothGatt source){return !closed&&gen==generation&&gatt==source;}
    private void result(Job job,Protocol.Frame frame,String error){if(job!=null&&job.result!=null)ui.post(()->job.result.done(frame,error));}
    public void connect(String key,VehicleIdentity identity,String password,String uid){h.post(()->{
        if(closed)return;
        disconnectInternal("正在准备连接",false);
        this.vehicleKey=key;this.identity=identity;this.password=password;this.uid=uid;
        try{
            Protocol.uint32(password);Protocol.uint32(uid);
            BluetoothManager manager=app.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter=manager==null?null:manager.getAdapter();
            if(adapter==null)throw new IllegalStateException("此设备没有蓝牙");
            if(!adapter.isEnabled())throw new IllegalStateException("请先打开手机蓝牙");
            BluetoothDevice target=adapter.getRemoteDevice(identity.mac);
            for(BluetoothDevice bonded:adapter.getBondedDevices()){
                if(identity.matches(bonded.getAddress())||identity.name.equals(bonded.getName())){target=bonded;break;}
            }
            open(target);
        }catch(Exception e){failure(e.getMessage());}
    });}
    /** Optional discovery only identifies the already-known vehicle, never an arbitrary nearby bike. */
    public void discover(String key,VehicleIdentity identity,String password,String uid){h.post(()->{
        if(closed)return;disconnectInternal("正在查找这台赤兔",false);this.vehicleKey=key;this.identity=identity;this.password=password;this.uid=uid;
        try{
            BluetoothAdapter adapter=app.getSystemService(BluetoothManager.class).getAdapter();
            if(adapter==null||!adapter.isEnabled())throw new IllegalStateException("请先打开手机蓝牙");
            scanner=adapter.getBluetoothLeScanner();int gen=generation;
            scan=new ScanCallback(){@Override public void onScanResult(int type,ScanResult found){h.post(()->{
                if(gen!=generation||scan==null)return;
                String name=found.getScanRecord()==null?null:found.getScanRecord().getDeviceName();
                if(identity.matches(found.getDevice().getAddress())||identity.name.equals(name)){stopScan();open(found.getDevice());}
            });}
            @Override public void onScanFailed(int code){h.post(()->{if(gen==generation)failure("蓝牙查找失败，代码 "+code);});}};
            publish("正在查找车辆");scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scan);
            timer(12000,()->failure("没有找到这台赤兔，请靠近车辆后重试"));
        }catch(Exception e){failure(e.getMessage());}
    });}
    private void stopScan(){if(scanner!=null&&scan!=null)try{scanner.stopScan(scan);}catch(Exception ignored){}scan=null;scanner=null;}
    private void open(BluetoothDevice device){
        cancelTimer();int gen=++generation;log.add("连接车辆尾号 "+identity.id.substring(8));publish("正在连接车辆");
        BluetoothGattCallback callback=new BluetoothGattCallback(){
            @Override public void onConnectionStateChange(BluetoothGatt source,int statusCode,int newState){h.post(()->{
                if(!live(gen,source))return;
                log.add("GATT connection status="+statusCode+" state="+newState);
                if(statusCode==0&&newState==BluetoothProfile.STATE_CONNECTED){
                    publish("已连接，正在读取服务");
                    if(!source.discoverServices()){failure("无法开始读取车辆服务");return;}
                    timer(15000,()->failure("读取车辆服务超时"));
                }else if(newState==BluetoothProfile.STATE_DISCONNECTED||statusCode!=0){
                    String detail=active==null?"连接已断开":"连接在等待车辆确认时断开，操作结果未知";
                    failure(detail+"（GATT "+statusCode+"）");
                }
            });}
            @Override public void onServicesDiscovered(BluetoothGatt source,int code){h.post(()->{
                if(!live(gen,source))return;
                if(code!=0){failure("读取车辆服务失败，GATT "+code);return;}
                BluetoothGattService service=source.getService(SERVICE);
                write=service==null?null:service.getCharacteristic(WRITE);status=service==null?null:service.getCharacteristic(STATUS);
                BluetoothGattCharacteristic reply=service==null?null:service.getCharacteristic(REPLY);
                if(write==null||reply==null||status==null||(write.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)==0
                    ||(reply.getProperties()&BluetoothGattCharacteristic.PROPERTY_INDICATE)==0){failure("车辆服务与 ECUV2 不一致，未发送指令");return;}
                BluetoothGattDescriptor descriptor=reply.getDescriptor(CCCD);
                if(descriptor==null||!source.setCharacteristicNotification(reply,true)){failure("无法监听车辆回复，未发送指令");return;}
                publish("正在开启车辆回复");
                boolean submitted;
                if(Build.VERSION.SDK_INT>=33)submitted=source.writeDescriptor(descriptor,BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)==BluetoothStatusCodes.SUCCESS;
                else{descriptor.setValue(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);submitted=source.writeDescriptor(descriptor);}
                if(!submitted){failure("无法开启车辆回复，未发送指令");return;}
                timer(10000,()->failure("开启车辆回复超时，未发送指令"));
            });}
            @Override public void onDescriptorWrite(BluetoothGatt source,BluetoothGattDescriptor descriptor,int code){h.post(()->{
                if(!live(gen,source)||!CCCD.equals(descriptor.getUuid()))return;
                if(code!=0){failure("开启回复失败，GATT "+code);return;}
                cancelTimer();ready=true;publish("正在验证车辆授权");
                enqueue(new Job(Protocol.LOGIN,Protocol.login(BleEngine.this.password,BleEngine.this.uid),true,(frame,error)->{
                    if(error==null)readStatus();
                }));
            });}
            @Override public void onCharacteristicWrite(BluetoothGatt source,BluetoothGattCharacteristic characteristic,int code){h.post(()->{
                if(!live(gen,source)||!WRITE.equals(characteristic.getUuid())||active==null)return;
                log.add("GATT write status="+code+" cmd="+Integer.toHexString(active.command));
                if(code!=0){failure("蓝牙写入失败，GATT "+code);return;}
                active.completion.writeFinished();
                // Never mark authenticated or claim the vehicle executed an operation here.
                if(active.completion.ready())finishCommand();else publish("已发送，等待车辆确认");
            });}
            @Override public void onCharacteristicChanged(BluetoothGatt source,BluetoothGattCharacteristic characteristic,byte[] value){received(source,characteristic,value);}
            @SuppressWarnings("deprecation") @Override public void onCharacteristicChanged(BluetoothGatt source,BluetoothGattCharacteristic characteristic){received(source,characteristic,characteristic.getValue());}
            private void received(BluetoothGatt source,BluetoothGattCharacteristic characteristic,byte[] value){
                byte[] copy=value==null?new byte[0]:value.clone();h.post(()->{
                    if(!live(gen,source)||!REPLY.equals(characteristic.getUuid()))return;
                    try{for(Protocol.Frame frame:decoder.accept(copy))receive(frame);}catch(Exception e){failure(e.getMessage());}
                });
            }
            @Override public void onCharacteristicRead(BluetoothGatt source,BluetoothGattCharacteristic characteristic,byte[] value,int code){read(source,characteristic,value,code);}
            @SuppressWarnings("deprecation") @Override public void onCharacteristicRead(BluetoothGatt source,BluetoothGattCharacteristic characteristic,int code){read(source,characteristic,characteristic.getValue(),code);}
            private void read(BluetoothGatt source,BluetoothGattCharacteristic characteristic,byte[] value,int code){
                byte[] copy=value==null?new byte[0]:value.clone();h.post(()->{
                    if(!live(gen,source)||active==null||active.command!=-1||!STATUS.equals(characteristic.getUuid()))return;
                    cancelTimer();Job done=active;active=null;
                    log.add("GATT read status="+code+" bytes="+copy.length+(code==0?" statusData="+Protocol.hex(copy):""));
                    publish(code==0?"车辆已验证，状态读取完成":"车辆已验证，状态读取失败（"+code+"）");
                    result(done,null,code==0?null:"状态读取失败");next();
                });
            }
        };
        gatt=device.connectGatt(app,false,callback,BluetoothDevice.TRANSPORT_LE);
        if(gatt==null){failure("无法建立蓝牙连接");return;}timer(15000,()->failure("连接超时，可尝试“重新查找”"));
    }
    private void enqueue(Job job){queue.add(job);next();}
    private void next(){
        if(active!=null||queue.isEmpty()||gatt==null||!ready)return;
        active=queue.removeFirst();Job job=active;
        try{
            if(job.command==-1){
                if(!gate.authenticated()||status==null)throw new IllegalStateException("请先验证车辆");
                if(!gatt.readCharacteristic(status))throw new IllegalStateException("无法读取车辆状态");
            }else{
                gate.begin(job.command);
                log.add("TX cmd="+Integer.toHexString(job.command)+" bytes="+job.data.length);
                if(job.command==SettingsSpec.PROX_SET)log.add("感应写入值="+Protocol.hex(Arrays.copyOfRange(job.data,6,job.data.length)));
                // Supported requests fit within ATT's default 20-byte payload, no MTU dependency.
                if(job.data.length>20)throw new IllegalStateException("指令超出本版长度限制");
                boolean submitted;
                if(Build.VERSION.SDK_INT>=33)submitted=gatt.writeCharacteristic(write,job.data,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS;
                else{write.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);write.setValue(job.data);submitted=gatt.writeCharacteristic(write);}
                if(!submitted)throw new IllegalStateException("指令没有进入蓝牙发送队列");
            }
            timer(10000,()->failure("车辆确认超时，操作结果未知；请查看实际车辆状态后重新连接"));
        }catch(Exception e){failure(e.getMessage());}
    }
    private void receive(Protocol.Frame frame){
        log.add("RX cmd="+Integer.toHexString(frame.command)+" kind="+frame.kind+" bytes="+frame.body.length);
        if(frame.command==SettingsSpec.PROX_GET||frame.command==SettingsSpec.HID_GET||frame.command==SettingsSpec.DIST_GET||frame.command==SettingsSpec.SOUND_GET)
            log.add("设置回读 cmd="+Integer.toHexString(frame.command)+" value="+Protocol.hex(frame.body));
        if(active==null||active.command==-1||!gate.matches(frame)){log.add("忽略非当前指令的回复");return;}
        Job job=active;
        try{
            if(!gate.complete(frame,job.common)){log.add("车辆正在异步处理");return;}
            job.reply=frame;job.completion.replyFinished();
            if(job.completion.ready())finishCommand();
        }catch(Exception e){
            job.error=e.getMessage();job.completion.replyFinished();
            if(job.completion.ready())finishCommand();
        }
    }
    private void finishCommand(){
        Job job=active;if(job==null||!job.completion.ready())return;
        cancelTimer();active=null;
        if(job.error==null){
            publish(job.command==Protocol.LOGIN?"车辆授权验证成功":"车辆已确认操作");result(job,job.reply,null);next();
        }else{
            log.add(job.error);result(job,null,job.error);
            if(job.command==Protocol.LOGIN)failure("车辆未接受当前授权，请更新授权后重试");
            else{publish("车辆已连接，操作未通过");next();}
        }
    }
    public void command(String expectedKey,int command,byte[] body,boolean common,Result result){h.post(()->{
        if(!expectedKey.equals(vehicleKey)||!gate.authenticated()){ui.post(()->result.done(null,"请先连接并验证当前车辆"));return;}
        try{enqueue(new Job(command,Protocol.frame(command,body),common,result));}catch(Exception e){ui.post(()->result.done(null,e.getMessage()));}
    });}
    public void readStatus(){h.post(()->{if(gate.authenticated())enqueue(new Job(-1,new byte[0],false,null));});}
    public void pair(){h.post(()->{
        if(gatt==null||!gate.authenticated()){publish("请先连接并验证车辆");return;}
        BluetoothDevice device=gatt.getDevice();
        if(device.getBondState()==BluetoothDevice.BOND_BONDED){publish("已保留手机现有配对");return;}
        if(device.createBond())publish("请在系统配对窗口中完成配对");else publish("系统未开始配对，请在手机蓝牙设置中检查");
    });}
    public void bondStatus(java.util.function.Consumer<String> callback){h.post(()->{
        String value;
        try{int state=gatt==null?BluetoothDevice.BOND_NONE:gatt.getDevice().getBondState();value=state==BluetoothDevice.BOND_BONDED?"手机系统配对：已配对（不等于感应已生效）":state==BluetoothDevice.BOND_BONDING?"手机系统配对：配对中":"手机系统配对：未配对";}
        catch(Exception e){value="手机系统配对：无法读取";}
        String result=value;ui.post(()->callback.accept(result));
    });}
    public void disconnect(){h.post(()->disconnectInternal("已断开连接",true));}
    private void failure(String error){disconnectInternal(error==null?"连接失败":error,true);}
    private void disconnectInternal(String message,boolean report){
        ++generation;cancelTimer();stopScan();ready=false;decoder.clear();gate.reset();
        Job old=active;active=null;result(old,null,message);
        while(!queue.isEmpty())result(queue.removeFirst(),null,message);
        BluetoothGatt oldGatt=gatt;gatt=null;write=null;status=null;
        if(oldGatt!=null){try{oldGatt.disconnect();}catch(Exception ignored){}try{oldGatt.close();}catch(Exception ignored){}}
        password=null;uid=null;if(report)publish(message);
    }
    public void close(){h.post(()->{disconnectInternal("已结束连接",false);closed=true;thread.quitSafely();});}
}
