package com.chitu.lite;

import java.util.Locale;

/** Identity comes from the selected authorization, never from a nearby-device guess. */
public final class VehicleIdentity {
    public final String id,mac,name;
    public VehicleIdentity(String value){
        id=normalize(value);StringBuilder address=new StringBuilder();
        for(int i=0;i<12;i+=2){if(i>0)address.append(':');address.append(id,i,i+2);}mac=address.toString();name="Q_BASH_"+id;
    }
    public static String normalize(String value){
        String text=value==null?"":value.trim().toUpperCase(Locale.ROOT);
        if(text.startsWith("Q_BASH_"))text=text.substring(7);
        if(!text.matches("[0-9A-F]{12}|([0-9A-F]{2}:){5}[0-9A-F]{2}|([0-9A-F]{2}-){5}[0-9A-F]{2}"))throw new IllegalArgumentException("车辆蓝牙地址无效");
        text=text.replace(":","").replace("-","");
        if(text.equals("000000000000")||text.equals("FFFFFFFFFFFF"))throw new IllegalArgumentException("车辆蓝牙地址无效");
        return text;
    }
    public boolean matches(String value){try{return id.equals(normalize(value));}catch(Exception e){return false;}}
}
