package com.chitu.lite;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

public final class Diagnostics {
    private final ArrayDeque<String> lines=new ArrayDeque<>();
    public synchronized void add(String message) {
        String safe=message==null?"未知错误":message.replaceAll("\\b1[3-9][0-9]{9}\\b","[手机号]")
            .replaceAll("eyJ[A-Za-z0-9_=.-]+","[令牌]");
        if (safe.length()>240) safe=safe.substring(0,240);
        lines.add(new SimpleDateFormat("HH:mm:ss.SSS",Locale.ROOT).format(new Date())+"  "+safe);
        while(lines.size()>180)lines.removeFirst();
    }
    public synchronized String text() { return "赤兔轻控 0.2.0\n车辆记录 · ECUV2\n"+String.join("\n",lines); }
}
