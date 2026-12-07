package com.chitu.lite;

import org.json.*;

/** Account sessions, per-vehicle BLE credentials and observed settings have separate scopes. */
public final class VehicleStore {
    private final Vault vault;
    public VehicleStore(Vault vault)throws Exception{this.vault=vault;vault.update(VehicleStore::migrate);}
    private static JSONObject copy(JSONObject value)throws Exception{return new JSONObject(value.toString());}
    public static String label(JSONObject car){String name=car.optString("nickname",car.optString("carNickName",""));if(name.isBlank())name=car.optString("carName","车辆");name=name.replaceAll("[\\p{Cntrl}]","");if(name.isBlank())name="车辆";return name.substring(0,Math.min(name.length(),40));}
    public static String tail(JSONObject car){try{String id=VehicleIdentity.normalize(car.optString("mac"));return id.substring(8);}catch(Exception e){String frame=car.optString("frame","");return frame.length()>4?frame.substring(frame.length()-4):"待核对";}}
    public static boolean isChitu(JSONObject car){String text=(car.optString("carName")+" "+car.optString("carType")+" "+car.optString("modelName")).toUpperCase(java.util.Locale.ROOT);return text.contains("赤兔")||text.contains("TL1200DT-8T")||text.contains("TL1200DT8T")||text.contains("CHITU");}
    public static boolean authorized(JSONObject car){try{if(car.optInt("modelType",-1)!=8||!car.optBoolean("chituConfirmed"))return false;VehicleIdentity.normalize(car.optString("mac"));Protocol.uint32(car.optString("uid"));Protocol.uint32(car.optString("password"));return true;}catch(Exception e){return false;}}
    private static JSONArray entries(JSONObject root)throws Exception{JSONArray list=root.optJSONArray("vehicles");if(list==null){list=new JSONArray();root.put("vehicles",list);}return list;}
    public static JSONObject find(JSONObject root,String id)throws Exception{JSONArray list=entries(root);for(int i=0;i<list.length();i++){JSONObject car=list.getJSONObject(i);if(id.equals(car.optString("id")))return car;}return null;}
    public static void migrate(JSONObject root)throws Exception{
        if(root.optInt("garageSchema",0)>=2)return;
        JSONArray list=entries(root);
        if(root.has("mac")&&root.has("password")&&root.has("uid")){
            String mac=VehicleIdentity.normalize(root.getString("mac"));boolean imported="import".equals(root.optString("source"));
            JSONObject car=new JSONObject().put("id","ble:"+mac).put("mac",mac).put("uid",root.getString("uid")).put("password",root.getString("password"))
                .put("source",imported?"import":"account").put("accountUid",imported?"":root.getString("uid")).put("modelType",8)
                .put("carName","赤兔").put("chituConfirmed",true).put("settings",new JSONObject());
            list.put(car);root.put("selectedVehicle",car.getString("id"));if(imported&&!root.has("token"))root.remove("uid");
        }
        for(String field:new String[]{"mac","password","source","verifiedAt","importedAt"})root.remove(field);
        root.put("garageSchema",2);
    }
    public JSONObject snapshot()throws Exception{return vault.load();}
    public JSONObject selected()throws Exception{JSONObject root=snapshot(),car=find(root,root.optString("selectedVehicle"));return car==null?new JSONObject():car;}
    public JSONObject get(String id)throws Exception{JSONObject car=find(snapshot(),id);if(car==null)throw new IllegalStateException("车辆已移出本机，请重新选择");return car;}
    public void select(String id)throws Exception{vault.update(root->{if(find(root,id)==null)throw new IllegalArgumentException("车辆不存在");root.put("selectedVehicle",id);});}
    public void rename(String id,String name)throws Exception{String safe=name.trim();if(safe.isEmpty()||safe.length()>30)throw new IllegalArgumentException("车辆备注需为 1–30 个字符");vault.update(root->{JSONObject car=find(root,id);if(car!=null)car.put("nickname",safe);});}
    public void remove(String id)throws Exception{vault.update(root->{JSONArray list=entries(root),next=new JSONArray();for(int i=0;i<list.length();i++)if(!id.equals(list.getJSONObject(i).optString("id")))next.put(list.get(i));root.put("vehicles",next);if(id.equals(root.optString("selectedVehicle")))root.put("selectedVehicle",next.length()>0?next.getJSONObject(0).optString("id"):"");});}
    public void accountLogin(String uid,String token)throws Exception{
        Protocol.uint32(uid);vault.update(root->{String prior=root.optString("uid");if(!prior.equals(uid)){
            JSONArray next=new JSONArray(),list=entries(root);for(int i=0;i<list.length();i++)if("import".equals(list.getJSONObject(i).optString("source")))next.put(list.get(i));root.put("vehicles",next);
            if(find(root,root.optString("selectedVehicle"))==null)root.put("selectedVehicle",next.length()>0?next.getJSONObject(0).getString("id"):"");
        }root.put("uid",uid).put("token",token);});
    }
    public void syncList(JSONArray cars)throws Exception{
        if(cars.length()>100)throw new IllegalArgumentException("账号车辆数量超过本版范围");
        vault.update(root->{String accountUid=root.optString("uid");Protocol.uint32(accountUid);JSONArray prior=entries(root),next=new JSONArray();java.util.HashSet<String> seen=new java.util.HashSet<>();
            for(int i=0;i<cars.length();i++){
                JSONObject row=cars.getJSONObject(i);String carId=row.optString("carId");if(carId.isBlank()||!seen.add(carId))throw new IllegalArgumentException("车辆列表编号缺失或重复，未更新");
                JSONObject existing=null;for(int n=0;n<prior.length();n++){JSONObject item=prior.getJSONObject(n);if(carId.equals(item.optString("carId"))&&accountUid.equals(item.optString("accountUid"))){existing=item;break;}}
                // Merge the migrated legacy entry only when its MAC can be proven from list data.
                String rowMac=row.optString("mac",row.optString("fmac",""));
                if(existing==null&&!rowMac.isBlank())for(int n=0;n<prior.length();n++){JSONObject item=prior.getJSONObject(n);try{if(VehicleIdentity.normalize(rowMac).equals(item.optString("mac"))){existing=item;break;}}catch(Exception ignored){}}
                JSONObject car=existing==null?new JSONObject():copy(existing);String id=existing==null?"car:"+accountUid+":"+carId:existing.getString("id");
                car.put("id",id).put("carId",carId).put("accountUid",accountUid);
                for(String key:new String[]{"carName","carNickName","carType","frame","shareCarFlag"})if(row.has(key))car.put(key,row.get(key));
                if(!car.has("source"))car.put("source","account");
                if(row.optInt("modelType",-1)>=0){car.put("modelType",row.optInt("modelType",-1));if(car.optInt("modelType")!=8){car.remove("uid");car.remove("password");}}
                car.put("chituConfirmed",car.optBoolean("chituConfirmed")||isChitu(car));next.put(car);
            }
            for(int n=0;n<prior.length();n++){JSONObject item=prior.getJSONObject(n);boolean retained=false;for(int j=0;j<next.length();j++)if(item.optString("id").equals(next.getJSONObject(j).optString("id")))retained=true;
                if(!retained&&("import".equals(item.optString("source"))||item.optString("carId").isEmpty()))next.put(item);
            }
            root.put("vehicles",next);if(find(root,root.optString("selectedVehicle"))==null)root.put("selectedVehicle",next.length()>0?next.getJSONObject(0).getString("id"):"");
        });
    }
    public void saveAuthorization(String selectedId,JSONObject control,boolean confirmed)throws Exception{
        vault.update(root->{JSONObject car=find(root,selectedId);if(car==null)throw new IllegalStateException("所选车辆已移除");
            String expected=car.optString("carId"),actual=control.optString("carId");boolean identityVerified=false;
            if(!expected.isBlank()&&!actual.isBlank()){if(!expected.equals(actual))throw new IllegalStateException("服务器返回了其他车辆，未保存授权");identityVerified=true;}
            String expectedFrame=car.optString("frame"),actualFrame=control.optString("frame");
            if(!expectedFrame.isBlank()&&!actualFrame.isBlank()){if(!expectedFrame.equals(actualFrame))throw new IllegalStateException("车辆车架号不匹配，未保存授权");identityVerified=true;}
            String mac=VehicleIdentity.normalize(control.optString("mac",control.optString("fmac","")));
            if(!car.optString("mac").isBlank()){if(!mac.equals(car.optString("mac")))throw new IllegalStateException("车辆蓝牙标识变化，未覆盖原钥匙");identityVerified=true;}
            if(!identityVerified)throw new IllegalStateException("服务器缺少可核对的车辆编号或车架号，未保存授权");
            if(control.optInt("modelType",-1)!=8)throw new IllegalStateException("这辆车的蓝牙协议暂不支持");
            if(!confirmed&&!car.optBoolean("chituConfirmed")&&!isChitu(control))throw new IllegalStateException("请先确认这辆车是赤兔");
            JSONObject passwords=control.optJSONObject("passwordInfo");if(passwords==null)throw new IllegalStateException("服务器没有返回蓝牙授权");
            boolean shared="true".equalsIgnoreCase(control.optString("shareCarFlag",car.optString("shareCarFlag","false")));JSONArray children=passwords.optJSONArray("children");
            String password=shared?(children==null?"":children.optString(0)):passwords.optString("main");String uid=root.optString("uid");Protocol.uint32(uid);Protocol.uint32(password);
            car.put("mac",mac).put("uid",uid).put("password",password).put("modelType",8).put("chituConfirmed",true).put("source","account").put("verifiedAt",System.currentTimeMillis());
            for(String key:new String[]{"carName","carType","carNickName","frame"})if(control.has(key))car.put(key,control.get(key));root.put("selectedVehicle",selectedId);
            JSONArray list=entries(root),merged=new JSONArray();
            for(int n=0;n<list.length();n++){
                JSONObject other=list.getJSONObject(n);
                if(!selectedId.equals(other.optString("id"))&&mac.equals(other.optString("mac"))){
                    if(!other.optString("carId").isEmpty()&&!expected.equals(other.optString("carId")))throw new IllegalStateException("其他车辆使用相同蓝牙标识，未保存授权");
                    for(String field:new String[]{"settings","nickname"})if(!car.has(field)&&other.has(field))car.put(field,other.get(field));
                }else merged.put(other);
            }root.put("vehicles",merged);
        });
    }
    public void addImported(JSONObject key)throws Exception{
        if(!authorized(key))throw new IllegalArgumentException("不是支持的赤兔蓝牙钥匙");
        vault.update(root->{JSONArray list=entries(root);JSONObject car=null;for(int i=0;i<list.length();i++)if(key.getString("mac").equals(list.getJSONObject(i).optString("mac"))){car=list.getJSONObject(i);break;}
            if(car==null){car=new JSONObject().put("id","ble:"+key.getString("mac"));list.put(car);}
            for(String field:new String[]{"mac","uid","password","modelType","chituConfirmed","carName"})car.put(field,key.get(field));car.put("source","import").put("importedAt",System.currentTimeMillis());root.put("selectedVehicle",car.getString("id"));
        });
    }
    public void settings(String id,JSONObject values)throws Exception{vault.update(root->{JSONObject car=find(root,id);if(car==null)return;JSONObject settings=car.optJSONObject("settings");if(settings==null)settings=new JSONObject();java.util.Iterator<String> keys=values.keys();while(keys.hasNext()){String key=keys.next();settings.put(key,values.get(key));}settings.put("readAt",System.currentTimeMillis());car.put("settings",settings);});}
}
