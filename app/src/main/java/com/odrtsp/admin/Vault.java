package com.odrtsp.admin;
import java.io.*;import android.system.Os;import java.security.*;import java.security.spec.*;import java.math.BigInteger;import java.util.*;import javax.crypto.*;import javax.crypto.spec.*;import javax.security.auth.x500.X500Principal;import android.security.KeyPairGeneratorSpec;
final class Vault {
 final Box b;final SecretKeySpec key;
 static final String alias="odrtsp.wrap.v1";boolean fallback;
 // Keep recovery copies outside AtomicFile's own .bak namespace.
 static File recovery(Box b){return new File(b.getFilesDir(),"vault-recovery");}
 static void reset(Box b)throws Exception{
  File dir=recovery(b);if(!dir.isDirectory()&&!dir.mkdir())throw new IOException("Recovery directory");
  for(String name:new String[]{"enc-refresh","wrapped"}){
   String original=b.read(name);File dst=new File(dir,name+".bak");
   if(original!=null&&!dst.exists()){
    File tmp=new File(dir,name+".partial");try(FileOutputStream out=new FileOutputStream(tmp)){out.write(original.getBytes("UTF-8"));out.getFD().sync();}
    if(!tmp.renameTo(dst))throw new IOException("Backup failed");
   }
  }
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  b.write("reauth","1");ks.deleteEntry(alias);
  File[] files=b.getFilesDir().listFiles();if(files==null)throw new IOException("Vault unreadable");
  for(File f:files)if(f.getName().startsWith("enc-")&&!f.delete()&&f.exists())throw new IOException("Reset interrupted");
  new android.util.AtomicFile(new File(b.getFilesDir(),"wrapped")).delete();
  b.log("Vault recovery copies retained; new device link required");
 }
 static void linked(Box b){for(String n:new String[]{"enc-refresh.bak","wrapped.bak"})new File(recovery(b),n).delete();}
 Vault(Box b,boolean allowFile)throws Exception{
  this.b=b;String local=b.read("private-key");SecretKeySpec result;
  if(local!=null){fallback=true;result=new SecretKeySpec(Box.dec(local),"AES");}
  else try{result=wrapped();}catch(KeyStoreException|ProviderException|UnrecoverableKeyException ex){
   // Never strand an existing credential by substituting a new key.
   if(!allowFile||b.read("wrapped")!=null||b.read("enc-refresh")!=null)throw ex;
   result=fileKey();
  }
  key=result;
 }
 SecretKeySpec fileKey()throws Exception{byte[] raw=b.random(32);File f=new File(b.getFilesDir(),"private-key");try(FileOutputStream out=b.openFileOutput("private-key",android.content.Context.MODE_PRIVATE)){Os.chmod(f.getPath(),0600);out.write(Box.enc(raw).getBytes("UTF-8"));out.getFD().sync();}catch(Exception ex){f.delete();throw ex;}fallback=true;b.log("Warning: token key stored in private file, not Android Keystore");return new SecretKeySpec(raw,"AES");}
 SecretKeySpec wrapped()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");try{ks.load(null);}catch(IOException ex){throw new KeyStoreException("Provider unavailable",ex);}String wrapped=b.read("wrapped");if(wrapped==null&&b.read("enc-refresh")!=null)throw new InvalidKeyException("Wrapper missing");if(wrapped==null){if(!ks.containsAlias(alias)){Calendar c=Calendar.getInstance(),end=(Calendar)c.clone();end.add(Calendar.YEAR,30);KeyPairGenerator g=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");g.initialize(new KeyPairGeneratorSpec.Builder(b).setAlias(alias).setSubject(new X500Principal("CN=RTSP Admin")).setSerialNumber(BigInteger.ONE).setStartDate(c.getTime()).setEndDate(end.getTime()).build());g.generateKeyPair();}byte[] raw=b.random(32);Cipher rsa=Cipher.getInstance("RSA/ECB/PKCS1Padding");java.security.cert.Certificate cert=ks.getCertificate(alias);if(cert==null)throw new InvalidKeyException("Wrapper certificate missing");rsa.init(Cipher.ENCRYPT_MODE,cert.getPublicKey());b.write("wrapped",Box.enc(rsa.doFinal(raw)));return new SecretKeySpec(raw,"AES");}else{if(!ks.containsAlias(alias))throw new Policy.MissingAlias();Cipher rsa=Cipher.getInstance("RSA/ECB/PKCS1Padding");rsa.init(Cipher.DECRYPT_MODE,ks.getKey(alias,null));try{return new SecretKeySpec(rsa.doFinal(Box.dec(wrapped)),"AES");}catch(BadPaddingException ex){throw new Policy.WrapPadding(ex);}}}
 synchronized void set(String k,String data)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");byte[] iv=b.random(12);c.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,iv));c.updateAAD(k.getBytes("UTF-8"));b.write("enc-"+k,Box.enc(iv)+":"+Box.enc(c.doFinal(data.getBytes("UTF-8"))));}
 synchronized String get(String k)throws Exception{String s=b.read("enc-"+k);if(s==null)return null;String[] f=s.split(":",-1);if(f.length!=2)throw new InvalidKeyException("Invalid vault record");try{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Box.dec(f[0])));c.updateAAD(k.getBytes("UTF-8"));return new String(c.doFinal(Box.dec(f[1])),"UTF-8");}catch(IllegalArgumentException malformed){throw new InvalidKeyException("Invalid vault record",malformed);}}
}
