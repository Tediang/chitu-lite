package com.chitu.lite;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Credentials never enter logs, backups or external storage. */
public final class Vault {
    private static final String ALIAS="chitu-lite.credentials.v1";
    private final SharedPreferences prefs;
    public Vault(Context context) { prefs=context.getSharedPreferences("vault",Context.MODE_PRIVATE); }
    private SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS,null);
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    public synchronized JSONObject load() throws Exception {
        String value=prefs.getString("sealed",null);
        if (value==null) return new JSONObject();
        byte[] bytes=Base64.decode(value,Base64.NO_WRAP);
        if (bytes.length<29) throw new IllegalStateException("本地授权已损坏，请重新登录");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,bytes,0,12));
        return new JSONObject(new String(cipher.doFinal(bytes,12,bytes.length-12),StandardCharsets.UTF_8));
    }
    public synchronized void save(JSONObject data) throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key());
        byte[] encrypted=cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
        byte[] joined=new byte[12+encrypted.length]; System.arraycopy(cipher.getIV(),0,joined,0,12);System.arraycopy(encrypted,0,joined,12,encrypted.length);
        if (!prefs.edit().putString("sealed",Base64.encodeToString(joined,Base64.NO_WRAP)).commit()) throw new IllegalStateException("保存授权失败");
    }
    public interface Update {void apply(JSONObject data) throws Exception;}
    public synchronized void update(Update action) throws Exception {
        JSONObject data=load();String before=data.toString();action.apply(data);if(!before.equals(data.toString()))save(data);
    }
    public String deviceId() {
        String id=prefs.getString("device",null);
        if (id==null) { id=UUID.randomUUID().toString().replace("-","");prefs.edit().putString("device",id).apply(); }
        return id;
    }
    public void clear() { prefs.edit().remove("sealed").commit(); }
}
