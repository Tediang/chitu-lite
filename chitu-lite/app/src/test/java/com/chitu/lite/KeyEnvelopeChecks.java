package com.chitu.lite;

import java.util.Arrays;
import java.nio.charset.StandardCharsets;

public final class KeyEnvelopeChecks {
    private static int checks;
    private static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private interface Action{void run()throws Exception;}
    private static void fails(Action action,String name)throws Exception{try{action.run();throw new AssertionError(name);}catch(IllegalArgumentException expected){checks++;}}
    public static void main(String[] args)throws Exception{
        char[] pass="Synthetic passphrase 123".toCharArray();byte[] plain="SYNTHETIC_BLE_CREDENTIALS".getBytes(StandardCharsets.UTF_8);
        byte[] file=KeyEnvelope.seal(plain,pass),other=KeyEnvelope.seal(plain,pass);
        check(Arrays.equals(plain,KeyEnvelope.open(file,pass)),"cross-instance round trip");
        check(!Arrays.equals(file,other),"fresh salt and nonce for each export");
        check(!new String(file,StandardCharsets.ISO_8859_1).contains("SYNTHETIC_BLE"),"no plaintext credential in file");
        fails(()->KeyEnvelope.open(file,"Different passphrase 123".toCharArray()),"wrong password rejected");
        byte[] tampered=file.clone();tampered[tampered.length-1]^=1;fails(()->KeyEnvelope.open(tampered,pass),"ciphertext tamper rejected");
        byte[] header=file.clone();header[10]^=1;fails(()->KeyEnvelope.open(header,pass),"salt/header tamper rejected");
        fails(()->KeyEnvelope.open(new byte[9000],pass),"oversized file rejected");
        fails(()->KeyEnvelope.open(Arrays.copyOf(file,20),pass),"truncated file rejected");
        fails(()->KeyEnvelope.seal(plain,"short".toCharArray()),"short password rejected");
        Arrays.fill(pass,'\0');System.out.println("PASS: "+checks+" key encryption checks; synthetic data only.");
    }
}
