package com.chitu.lite;

import java.util.Arrays;
import java.util.List;

/** JVM-only regression vectors derived from the original ECUV2 implementation. */
public final class ProtocolVectors {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static byte[] hex(String value){byte[] out=new byte[value.length()/2];for(int i=0;i<out.length;i++)out[i]=(byte)Integer.parseInt(value.substring(2*i,2*i+2),16);return out;}
    private static Protocol.Frame reply(int command,int result){return new Protocol.Decoder().accept(Protocol.frame(command,new byte[]{(byte)result})).get(0);}
    private static void fails(Runnable action,String name){try{action.run();throw new AssertionError("Expected rejection: "+name);}catch(IllegalArgumentException|IllegalStateException expected){checks++;}}
    public static void main(String[] args){
        check(Protocol.hex(Protocol.login("16909060","287454020")).equals("A700000A10010102030411223344"),"Login must use the original big-endian vector");
        check(Protocol.uint32("4294967295")==0xffffffffL,"UINT32 maximum");
        fails(()->Protocol.uint32("4294967296"),"overflow");fails(()->Protocol.uint32("-1"),"negative");fails(()->Protocol.uint32(""),"missing password");
        fails(()->Protocol.frame(0x1000,new byte[8]),"binding forbidden");fails(()->Protocol.frame(0x9999,new byte[0]),"unknown command forbidden");
        byte[] ack=Protocol.frame(Protocol.LOGIN,new byte[]{0});Protocol.Decoder split=new Protocol.Decoder();
        check(split.accept(Arrays.copyOfRange(ack,0,1)).isEmpty(),"single-byte indication fragment");
        check(split.accept(Arrays.copyOfRange(ack,1,4)).isEmpty(),"header-only fragment");
        List<Protocol.Frame> done=split.accept(Arrays.copyOfRange(ack,4,ack.length));check(done.size()==1&&done.get(0).command==Protocol.LOGIN,"reassemble indication");
        byte[] joined=new byte[ack.length*2];System.arraycopy(ack,0,joined,0,ack.length);System.arraycopy(ack,0,joined,ack.length,ack.length);
        check(new Protocol.Decoder().accept(joined).size()==2,"coalesced indications");
        check(new Protocol.Decoder().accept(hex("A7000300011000")).isEmpty(),"third-party little-endian header must not produce a valid ACK");
        fails(()->new Protocol.Decoder().accept(hex("A700000110")),"invalid short length");
        Protocol.Gate gate=new Protocol.Gate();fails(()->gate.begin(Protocol.CONTROL),"control before login");
        gate.begin(Protocol.LOGIN);check(!gate.authenticated(),"begin/write queued is not login success");
        check(!gate.complete(reply(Protocol.CONTROL,0),true)&&!gate.authenticated(),"unrelated ACK cannot authenticate");
        fails(()->gate.complete(reply(Protocol.LOGIN,1),true),"business FAIL cannot authenticate");check(!gate.authenticated(),"failure leaves unauthenticated");
        gate.begin(Protocol.LOGIN);check(!gate.complete(reply(Protocol.LOGIN,2),true)&&!gate.authenticated(),"ASYNC is not success");
        check(gate.complete(reply(Protocol.LOGIN,0),true)&&gate.authenticated(),"only matching business OK authenticates");
        gate.begin(Protocol.CONTROL);fails(()->gate.complete(reply(Protocol.CONTROL,8),true),"unsupported control is not success");
        check(gate.authenticated(),"rejected control does not invent logout");
        gate.reset();check(!gate.authenticated()&&!gate.matches(reply(Protocol.LOGIN,0)),"disconnect invalidates authentication and stale ACK");
        check(Target.matches("f6:75:19:2f:ec:1d")&&!Target.matches("80:BC:00:0C:94:3A"),"only the user's target matches");
        check(Protocol.hex(Protocol.frame(SettingsSpec.PROX_SET,new byte[]{(byte)SettingsSpec.OPEN})).equals("A7000003203101"),"a1.encode maps OpCode.OPEN to wire byte 1, not ordinal 5");
        check(Protocol.hex(Protocol.frame(SettingsSpec.PROX_SET,new byte[]{(byte)SettingsSpec.CLOSE})).equals("A7000003203100"),"a1.encode maps OpCode.CLOSE to wire byte 0, not ordinal 6");
        VehicleIdentity other=new VehicleIdentity("AA:BB:CC:00:00:02");
        check(other.id.equals("AABBCC000002")&&other.name.equals("Q_BASH_AABBCC000002"),"dynamic identity is not fixed to original bike");
        check(other.matches("aa-bb-cc-00-00-02")&&!other.matches("AABBCC000001"),"discovery only matches selected vehicle");
        fails(()->new VehicleIdentity("garbage AABBCC000002"),"arbitrary text cannot become a MAC");
        fails(()->new VehicleIdentity("000000000000"),"zero MAC rejected");
        fails(()->new VehicleIdentity("FFFFFFFFFFFF"),"broadcast MAC rejected");
        GattCompletion earlyReply=new GattCompletion();earlyReply.replyFinished();
        check(!earlyReply.ready(),"early vehicle reply must not release the GATT queue");
        earlyReply.writeFinished();check(earlyReply.ready(),"release only after local write and vehicle reply");
        GattCompletion earlyWrite=new GattCompletion();earlyWrite.writeFinished();
        check(!earlyWrite.ready(),"local write alone is not vehicle success");
        earlyWrite.replyFinished();check(earlyWrite.ready(),"normal callback order completes");
        check(!new GattCompletion().ready(),"a new job cannot reuse prior completion");
        System.out.println("PASS: "+checks+" protocol and authentication regression checks; no network or Bluetooth used.");
    }
}
