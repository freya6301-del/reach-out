package org.example.reachout;

import android.content.Context;
import android.security.keystore.*;
import org.json.JSONObject;
import java.io.*;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class LocalConfig {
    final String base,token;
    LocalConfig(String url,String key){
        base=Endpoint.parse(url);
        if(!key.matches("[!-~]{16,512}"))throw new IllegalArgumentException();
        token=key;
    }
    private static final String ALIAS="reach-out-endpoint";
    private static File file(Context c){return new File(c.getNoBackupFilesDir(),"endpoint.bin");}
    private static SecretKey key()throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    void save(Context c)throws Exception{
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");aes.init(Cipher.ENCRYPT_MODE,key());
        byte[] data=aes.doFinal(new JSONObject().put("url",base).put("token",token).toString().getBytes("UTF-8"));
        File tmp=File.createTempFile("cfg",".tmp",c.getNoBackupFilesDir());
        try{
            try(FileOutputStream out=new FileOutputStream(tmp)){out.write(aes.getIV());out.write(data);}
            if(!tmp.renameTo(file(c)))throw new IOException();
        }finally{tmp.delete();}
    }
    static LocalConfig read(Context c)throws Exception{
        byte[] data=java.nio.file.Files.readAllBytes(file(c).toPath());
        Cipher aes=Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,data,0,12));
        JSONObject j=new JSONObject(new String(aes.doFinal(data,12,data.length-12),"UTF-8"));
        return new LocalConfig(j.getString("url"),j.getString("token"));
    }
    static boolean clear(Context c){return !file(c).exists()||file(c).delete();}
}
