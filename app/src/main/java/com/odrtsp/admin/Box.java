package com.odrtsp.admin;
import android.app.*;import android.util.*;import java.io.*;import java.security.*;import java.util.*;import javax.crypto.*;import javax.crypto.spec.*;import com.google.gson.*;import android.os.SystemClock;
public class Box extends Application {
 static Box box; final Gson json=new Gson(); volatile Config cfg; volatile long revision; final ArrayDeque<String> logs=new ArrayDeque<>();final SecureRandom rng=new SecureRandom();byte[] salt,hash;final LinkedHashMap<String,Long> sessions=new LinkedHashMap<>();
 public void onCreate(){super.onCreate();box=this;Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();Thread.setDefaultUncaughtExceptionHandler((thread,err)->{try{if(hash!=null)Boot.alarm(this,10000);}finally{if(previous!=null)previous.uncaughtException(thread,err);}});try{String s=read("config");cfg=s==null?new Config():json.fromJson(s,Config.class);cfg.validate(null);String p=read("password");if(p!=null){String[] v=p.split(":");salt=dec(v[0]);hash=dec(v[1]);}}catch(Exception e){cfg=new Config();log("Invalid local state; recorders disabled");}}
 static String enc(byte[] b){return android.util.Base64.encodeToString(b,2);} static byte[] dec(String s){return android.util.Base64.decode(s,2);} byte[] random(int n){byte[] b=new byte[n];rng.nextBytes(b);return b;}
 synchronized void write(String name,String data)throws IOException{AtomicFile f=new AtomicFile(new File(getFilesDir(),name));FileOutputStream o=f.startWrite();try{o.write(data.getBytes("UTF-8"));f.finishWrite(o);}catch(IOException e){f.failWrite(o);throw e;}}
 synchronized String read(String name)throws IOException{AtomicFile f=new AtomicFile(new File(getFilesDir(),name));try{return new String(f.readFully(),"UTF-8");}catch(FileNotFoundException e){return null;}}
 synchronized void log(String s){if(logs.size()==128)logs.remove();logs.add(System.currentTimeMillis()+" "+s);} synchronized String logJson(){return json.toJson(logs);}
 byte[] derive(String p,byte[] s)throws Exception{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(new PBEKeySpec(p.toCharArray(),s,100000,256)).getEncoded();}
 synchronized void password(String p)throws Exception{if(p.length()<10||p.length()>256)throw Config.bad();byte[] s=random(16),h=derive(p,s);write("password",enc(s)+":"+enc(h));salt=s;hash=h;sessions.clear();}
 String login(String p)throws Exception{byte[] expected,s;synchronized(this){expected=hash;s=salt;}
  if(expected==null||p.length()>256||!MessageDigest.isEqual(expected,derive(p,s)))return null;
  synchronized(this){if(expected!=hash)return null;pruneSessions();if(sessions.size()>=4)sessions.remove(sessions.keySet().iterator().next());String token=enc(random(16));sessions.put(token,SystemClock.elapsedRealtime()+43200000);return token;}}
 void pruneSessions(){long now=SystemClock.elapsedRealtime();Iterator<Long> it=sessions.values().iterator();while(it.hasNext())if(it.next()<=now)it.remove();}
 synchronized boolean valid(String token){pruneSessions();return token!=null&&sessions.containsKey(token);}
 synchronized void saveCamera(int slot,String url,boolean enabled)throws IOException{
  if(slot<1||slot>Config.MAX_CAMERAS)throw Config.bad();
  Config c=copyConfig();
  if(slot>c.cameras.length){
   int before=c.cameras.length;
   c.cameras=Arrays.copyOf(c.cameras,slot);
   for(int i=before;i<slot;i++)c.cameras[i]=new Config.Cam();
  }
  c.cameras[slot-1].enabled=enabled;
  c.cameras[slot-1].rtspUrl=url;
  save(c);
 }
 JsonArray cameraSlots(){
  Config.Cam[] cams=cfg.cameras;
  JsonArray slots=new JsonArray();
  for(int i=0;i<Config.MAX_CAMERAS;i++){
   Config.Cam cam=i<cams.length?cams[i]:null;
   JsonObject item=new JsonObject();
   item.addProperty("id",i+1);
   item.addProperty("enabled",cam!=null&&cam.enabled);
   item.addProperty("hasUrl",cam!=null&&!cam.rtspUrl.isEmpty());
   slots.add(item);
  }
  return slots;
 }
 synchronized void save(Config c)throws IOException{
  if(c==null)throw new Config.Invalid("Configuration must be a JSON object.");
  c.validate(cfg);String s=json.toJson(c);if(!s.equals(json.toJson(cfg))){write("config",s);cfg=c;revision++;}
 }
 Config copyConfig(){return json.fromJson(json.toJson(cfg),Config.class);}
 Config redacted(){Config c=copyConfig();for(Config.Cam cam:c.cameras)cam.rtspUrl="";return c;}
}
