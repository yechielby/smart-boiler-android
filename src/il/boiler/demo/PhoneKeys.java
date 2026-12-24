package il.boiler.demo;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Project credentials are encrypted before file I/O. No backup/transfer or plaintext fallback. */
final class PhoneKeys {
    private static final String STORE="AndroidKeyStore", ALIAS="boiler-tuya-device-local-v1";
    private static final String AES="AES/GCM/NoPadding";
    private final AtomicFile file;
    PhoneKeys(Context context){file=new AtomicFile(new File(context.getNoBackupFilesDir(),"tuya-project-v1.bin"));}
    boolean exists(){return file.getBaseFile().exists();}
    private static KeyStore store()throws Exception{KeyStore s=KeyStore.getInstance(STORE);s.load(null);return s;}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore s=store();SecretKey existing=(SecretKey)s.getKey(ALIAS,null);
        if(existing!=null)return existing;
        if(!create)throw new IOException("Missing device key");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,STORE);
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return g.generateKey();
    }
    void save(TuyaClient.Keys k)throws Exception{
        byte[] a=k.client.getBytes(StandardCharsets.US_ASCII),d=k.device.getBytes(StandardCharsets.US_ASCII);
        byte[] plain=new byte[2+a.length+d.length+k.secret.length];
        plain[0]=(byte)a.length;plain[1]=(byte)d.length;
        System.arraycopy(a,0,plain,2,a.length);System.arraycopy(d,0,plain,2+a.length,d.length);
        System.arraycopy(k.secret,0,plain,2+a.length+d.length,k.secret.length);
        byte[] encrypted;byte[] iv;
        try{Cipher c=Cipher.getInstance(AES);c.init(Cipher.ENCRYPT_MODE,key(true));iv=c.getIV();encrypted=c.doFinal(plain);}
        finally{Arrays.fill(plain,(byte)0);}
        if(iv.length!=12)throw new IOException("Unsupported IV");
        FileOutputStream out=file.startWrite();
        try{out.write(1);out.write(iv);out.write(encrypted);file.finishWrite(out);}
        catch(Exception e){file.failWrite(out);throw e;}
    }
    TuyaClient.Keys load()throws Exception{
        byte[] blob=file.readFully();if(blob.length<31||blob.length>512||blob[0]!=1)throw new IOException("Invalid protected file");
        Cipher c=Cipher.getInstance(AES);c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,blob,1,12));
        byte[] p=c.doFinal(blob,13,blob.length-13);
        try{
            if(p.length<3)throw new IOException("Invalid protected fields");
            int a=p[0]&255,d=p[1]&255,pos=2+a+d;
            if(pos>=p.length)throw new IOException("Invalid protected lengths");
            TuyaClient.Keys k=new TuyaClient.Keys(new String(p,2,a,StandardCharsets.US_ASCII),Arrays.copyOfRange(p,pos,p.length),new String(p,2+a,d,StandardCharsets.US_ASCII));
            if(!TuyaClient.valid(k)){k.clear();throw new IOException("Invalid fields");}return k;
        }finally{Arrays.fill(p,(byte)0);}
    }
    void remove() throws Exception{
        // Deleting the key first makes even filesystem remnants unusable on this app installation.
        store().deleteEntry(ALIAS);file.delete();
        if(exists())throw new IOException("Protected file removal failed");
    }
}
