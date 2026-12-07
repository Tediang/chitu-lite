package com.chitu.lite;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Versioned password-encrypted transfer, independent of the device Keystore. */
public final class KeyEnvelope {
    private static final byte[] MAGIC="CHITUKEY1".getBytes(StandardCharsets.US_ASCII);
    private static final int HEADER=9+16+12,ITERATIONS=210000;
    public static final int MAX_FILE_BYTES=8192;
    private KeyEnvelope(){}
    public static void checkPassword(char[] password){
        if(password==null||password.length<10||password.length>128)throw new IllegalArgumentException("分享密码需为 10–128 个字符");
    }
    private static byte[] derive(char[] password,byte[] salt) throws Exception {
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITERATIONS,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        finally{spec.clearPassword();}
    }
    public static byte[] seal(byte[] plain,char[] password) throws Exception {
        checkPassword(password);if(plain==null||plain.length>4096)throw new IllegalArgumentException("钥匙内容长度不匹配");
        byte[] header=new byte[HEADER];new SecureRandom().nextBytes(header);System.arraycopy(MAGIC,0,header,0,MAGIC.length);
        byte[] key=derive(password,Arrays.copyOfRange(header,9,25));
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,header,25,12));cipher.updateAAD(header);
            byte[] encrypted=cipher.doFinal(plain);byte[] file=Arrays.copyOf(header,header.length+encrypted.length);System.arraycopy(encrypted,0,file,header.length,encrypted.length);return file;
        }finally{Arrays.fill(key,(byte)0);}
    }
    public static byte[] open(byte[] file,char[] password) throws Exception {
        checkPassword(password);
        if(file==null||file.length<HEADER+16||file.length>MAX_FILE_BYTES||!Arrays.equals(MAGIC,Arrays.copyOf(file,9)))throw new IllegalArgumentException("不是支持的赤兔加密钥匙文件");
        byte[] key=derive(password,Arrays.copyOfRange(file,9,25));
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,file,25,12));cipher.updateAAD(Arrays.copyOf(file,HEADER));
            return cipher.doFinal(file,HEADER,file.length-HEADER);
        }catch(java.security.GeneralSecurityException error){throw new IllegalArgumentException("密码不正确或钥匙文件已损坏");}
        finally{Arrays.fill(key,(byte)0);}
    }
}
