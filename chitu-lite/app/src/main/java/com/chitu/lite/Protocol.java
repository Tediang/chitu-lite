package com.chitu.lite;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Independently implemented from the ECUV2 methods recorded in tailg-analysis. */
public final class Protocol {
    public static final int LOGIN = 0x1001, CONTROL = 0x1002;
    public static final int DISARM = 1, ARM = 2;
    private Protocol() {}
    public static long uint32(String value) {
        if (value == null || !value.matches("[0-9]{1,10}")) throw new IllegalArgumentException("授权信息不是有效整数");
        long n = Long.parseLong(value);
        if (n > 0xffffffffL) throw new IllegalArgumentException("授权信息超出协议范围");
        return n;
    }
    public static byte[] login(String password, String uid) {
        return frame(LOGIN, ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            .putInt((int)uint32(password)).putInt((int)uint32(uid)).array());
    }
    public static boolean allowed(int command) {
        // Binding, reset, firmware upgrade and credential replacement are never exposed.
        return command == LOGIN || command == CONTROL || SettingsSpec.allowed(command);
    }
    public static byte[] frame(int command, byte[] body) {
        if (!allowed(command)) throw new IllegalArgumentException("此版本不支持这项指令");
        if (body.length > 4090) throw new IllegalArgumentException("指令过长");
        return ByteBuffer.allocate(body.length+6).order(ByteOrder.BIG_ENDIAN)
            .put((byte)0xa7).put((byte)0).putShort((short)(body.length+2)).putShort((short)command).put(body).array();
    }
    public static final class Frame {
        public final int kind, command;
        public final byte[] body;
        Frame(byte[] bytes) { kind = (bytes[1] & 255) >>> 4; command = u16(bytes,4); body = Arrays.copyOfRange(bytes,6,bytes.length); }
        public int result() { return body.length == 0 ? -1 : body[0] & 255; }
    }
    public static int u16(byte[] bytes, int offset) { return ((bytes[offset]&255)<<8)|(bytes[offset+1]&255); }
    public static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format("%02X",b&255));
        return out.toString();
    }
    public static final class Decoder {
        private byte[] pending = new byte[0];
        public void clear() { pending = new byte[0]; }
        public List<Frame> accept(byte[] value) {
            if (value == null || value.length == 0) return new ArrayList<>();
            if (pending.length + value.length > 8192) { clear(); throw new IllegalArgumentException("车辆回复超过限制"); }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            buffer.write(pending,0,pending.length); buffer.write(value,0,value.length);
            byte[] all = buffer.toByteArray(); List<Frame> frames = new ArrayList<>(); int p=0;
            while (all.length-p >= 4) {
                if ((all[p]&255)!=0xa7) { clear(); throw new IllegalArgumentException("车辆回复帧头不匹配"); }
                int length = u16(all,p+2);
                if (length < 2 || length > 4092) { clear(); throw new IllegalArgumentException("车辆回复长度不匹配"); }
                int total=length+4;
                if (all.length-p < total) break;
                frames.add(new Frame(Arrays.copyOfRange(all,p,p+total))); p+=total;
            }
            pending=Arrays.copyOfRange(all,p,all.length); return frames;
        }
    }
    /** GATT write completion is deliberately not authentication success. */
    public static final class Gate {
        private int expected=-1;
        private boolean authenticated;
        public void begin(int command) {
            if (expected != -1) throw new IllegalStateException("请等待上一条车辆回复");
            if (!allowed(command)) throw new IllegalArgumentException("不允许的指令");
            if (command != LOGIN && !authenticated) throw new IllegalStateException("请先连接并验证车辆");
            expected=command;
        }
        public boolean matches(Frame frame) { return expected != -1 && frame.command==expected; }
        public boolean complete(Frame frame, boolean commonResult) {
            if (!matches(frame)) return false;
            if (frame.kind!=0) {int command=expected;expected=-1;if(command==LOGIN)authenticated=false;throw new IllegalArgumentException("车辆拒绝指令，协议状态 "+frame.kind);}
            if (commonResult && frame.result()==2) return false; // ASYNC, keep waiting.
            int cmd=expected; expected=-1;
            if (commonResult && frame.result()!=0) {
                if (cmd==LOGIN) authenticated=false;
                throw new IllegalArgumentException("车辆未接受指令，结果码 "+frame.result());
            }
            if (cmd==LOGIN) authenticated=true;
            return true;
        }
        public boolean authenticated() { return authenticated; }
        public void reset() { expected=-1; authenticated=false; }
    }
}
