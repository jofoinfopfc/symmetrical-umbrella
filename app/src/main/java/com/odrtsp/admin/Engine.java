package com.odrtsp.admin;
import java.lang.Process;import android.app.*;import android.content.*;import android.os.*;import android.net.*;import java.io.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicBoolean;import com.google.gson.*;
public class Engine extends Service {
 final Box b=Box.box;final Metrics metrics=new Metrics(this);Pool pool;long totalRam;volatile Media[] cams={};volatile Cloud cloud;volatile Web web;volatile String nativeState="CHECKING",error="";volatile boolean dead,failed;volatile boolean reload;long rev=-1;volatile long planAt,planRev=-1;volatile int cachedGap;volatile Thread uploader,spiller;PowerManager.WakeLock wake;final ScheduledExecutorService supervisor=Executors.newSingleThreadScheduledExecutor();final ExecutorService snap=Executors.newSingleThreadExecutor();final LinkedHashSet<Media> snapshotRequests=new LinkedHashSet<>();boolean snapshotWorker;
 final List<Media> retired=new ArrayList<>();volatile boolean muxPeriods;volatile long cloudRetry;volatile boolean reauth;
 android.net.wifi.WifiManager.WifiLock wifi;
 long budget(){return (long)pool.limit*Pool.BLOCK;}
 synchronized void requestSnapshot(Media m){if(dead||Media.now()-m.jpegAt<=2000&&m.jpeg!=null)return;snapshotRequests.add(m);if(snapshotWorker)return;snapshotWorker=true;snap.execute(this::snapshots);}
 void snapshots(){for(;;){Media m;synchronized(this){Iterator<Media> it=snapshotRequests.iterator();if(dead||!it.hasNext()){snapshotWorker=false;return;}m=it.next();it.remove();}Media.Segment seg;synchronized(m){seg=m.live.peekLast();if(seg==null||seg.session!=m.sessionId||Media.now()-seg.capture>10000||!"RECORDING".equals(m.state)||seg.capture==m.jpegAt)continue;seg.blob.retain();}try{byte[] bytes=jpeg(seg.blob);synchronized(m){if(m.sessionId==seg.session&&"RECORDING".equals(m.state)){m.jpeg=bytes;m.jpegAt=seg.capture;}}}catch(Exception ignored){}finally{seg.blob.release();}}}
 final Object gate=new Object();long serial;volatile long flash,flashDay,spoolBytes,extraLost;volatile int queue;File spool;final Set<String> active=new HashSet<>();volatile boolean testPending;volatile String testResult="Not run";final Object connected=new Object();ConnectivityManager.NetworkCallback netCallback;BroadcastReceiver netReceiver;volatile Media.Clip inflight;volatile String lastLoss="";
 static class Measurement{final Config.Cam cfg;final long at;final int width,height,kbps;final String video,audio;Measurement(Media m){cfg=m.cfg;at=m.goodAt;width=m.width;height=m.height;kbps=m.kbps;video=m.video;audio=m.audio;}}
 final Measurement[] good=new Measurement[8];
 synchronized void remember(Media m){if(!m.stop)good[m.id]=new Measurement(m);}
 synchronized void forget(Media m){if(!m.stop)good[m.id]=null;}
 synchronized void restore(Media m){Measurement g=good[m.id];if(g==null||!Capacity.fresh(Media.now(),g.at)||!same(g.cfg,m.cfg))return;m.goodAt=g.at;m.width=g.width;m.height=g.height;m.audio=g.audio;m.video=g.video;m.kbps=g.kbps;}
 synchronized long sequence(){return serial++;}String ff(){return new File(getApplicationInfo().nativeLibraryDir,"libffmpeg.so").getPath();}static void kill(Process p){if(Build.VERSION.SDK_INT>=26)p.destroyForcibly();else p.destroy();}
 public void onCreate(){super.onCreate();NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);Notification.Builder n;if(Build.VERSION.SDK_INT>=26){NotificationChannel ch=new NotificationChannel("core","Recorder",NotificationManager.IMPORTANCE_LOW);nm.createNotificationChannel(ch);n=new Notification.Builder(this,"core");}else n=new Notification.Builder(this);startForeground(41,n.setContentTitle("RTSP Admin").setContentText("Recorder service active").setSmallIcon(android.R.drawable.presence_video_online).build());ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);totalRam=mi.totalMem;pool=new Pool(Math.min(1L<<30,Math.max(48L<<20,totalRam/5)));serial=Math.abs(new java.security.SecureRandom().nextLong()>>>12);spool=new File(getFilesDir(),"spool");spool.mkdirs();metrics.load();File[] partials=spool.listFiles((dir,name)->name.endsWith(".partial"));if(partials!=null)for(File part:partials){if(part.delete())b.log("Incomplete spill removed after restart");}wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"odrtsp:record");wake.acquire();android.net.wifi.WifiManager wm=(android.net.wifi.WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
 // LOW_LATENCY (API 29+) is foreground/screen dependent. Keep HIGH_PERF for screen-off recording.
 if(wm!=null)try{wifi=wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,"odrtsp:wifi");wifi.acquire();}catch(RuntimeException ex){error="Wi-Fi lock unavailable";b.log(error);}
 startWorkers();watchNetwork();Boot.alarm(this,60000);
 supervisor.scheduleWithFixedDelay(()->{try{supervise();}catch(Throwable x){b.log("Supervisor failed: "+x.getClass().getSimpleName());}},0,15,TimeUnit.SECONDS);
 }
 final long startedAt=Media.now();volatile long upBeat=startedAt,spillBeat=startedAt,camBeat=startedAt,lastUpload=-1;
 volatile long upRestarts,spillRestarts;long lastNotice=-1,lastSummary=-1;volatile long oldestDisk;volatile String[] quarantinedNames={};
 volatile String nativeReason="Pending";int nativeFailures,previousSlots=-1;long probeAt;
 int attempts,failedStarts,padding;boolean counted;long paddingAt=-300000;
 boolean allowFile(){return Policy.fallback(failedStarts,attempts);}
 void initCloud(long now)throws Exception{
  if(cloud!=null||now<cloudRetry)return;
  try{Cloud next=new Cloud(this);b.write("vault-failed-starts","0");failedStarts=attempts=padding=0;counted=false;reauth=false;cloud=next;}
  catch(Exception x){
   boolean transientKey=x instanceof java.security.KeyStoreException||x instanceof java.security.ProviderException||x instanceof java.security.UnrecoverableKeyException;
   if(transientKey&&!counted){String old=b.read("vault-failed-starts");failedStarts=1+(old==null?0:Integer.parseInt(old));b.write("vault-failed-starts",Integer.toString(failedStarts));counted=true;}
   if(!(x instanceof Policy.WrapPadding))paddingAt=-300000;
   if(x instanceof Policy.WrapPadding){if(now-paddingAt>=300000){padding++;paddingAt=now;}}else padding=0;
   cloudRetry=now+Policy.delay(++attempts);
   if(Policy.corrupt(x,padding)){Vault.reset(b);reauth=true;padding=0;cloudRetry=now+30000;}
   else b.log("Vault unavailable; keeping credentials ("+x.getClass().getSimpleName()+")");
  }
 }
 void startWorkers(){
  if(dead)return;
  if(uploader==null||!uploader.isAlive()){if(uploader!=null)upRestarts++;uploader=new Thread(()->guard(null,true),"uploader");uploader.start();}
  if(spiller==null||!spiller.isAlive()){if(spiller!=null)spillRestarts++;spiller=new Thread(()->guard(null,false),"spiller");spiller.start();}
 }
 void guard(Media m,boolean upload){
  while(!dead&&(m==null||!m.stop))try{if(m!=null)m.run();else if(upload)uploads();else pressure();}
  catch(Throwable x){if(m!=null){Process child=m.process;if(child!=null){kill(child);try{child.waitFor();}catch(InterruptedException ignored){}m.process=null;}m.restarts++;}else if(upload)upRestarts++;else spillRestarts++;
   b.log("Worker recovered: "+Thread.currentThread().getName()+" "+x.getClass().getSimpleName());sleep(5000);}
 }
 void startCam(Media m){
  Thread previous=null;synchronized(gate){for(Media old:retired)if(old.id==m.id&&old.thread.isAlive())previous=old.thread;}
  final Thread before=previous;
  m.thread=new Thread(()->{
   // No overlap during a URL/config change. Wait only in this slot, not the supervisor/gate.
   if(before!=null)while(before.isAlive())try{before.join();}catch(InterruptedException ignored){}
   if(!m.stop&&!dead)guard(m,false);
  },"camera-"+m.id);m.thread.start();
 }
 void nativeCheck(long now){
  if("OK".equals(nativeState)||now<probeAt)return;
  try{
   File executable=new File(ff());
   if(!executable.isFile())throw new IOException("FFmpeg is missing from the installed app. Rebuild and install the complete ARM APK (see BUILD-FIRST.md).");
   if(!executable.canExecute())throw new IOException("Android did not extract FFmpeg as an executable. Install the verified APK produced by the build.");
   String version=tool("-version");if(!version.split("\\n",2)[0].contains(BuildConfig.FFMPEG_VERSION))throw new IOException("Unexpected ffmpeg version");
   if(!tool("-h","demuxer=rtsp").contains("-timeout"))throw new IOException("RTSP timeout option missing");
   String mux=tool("-h","muxer=mpegts");muxPeriods=mux.contains("-pat_period")&&mux.contains("-sdt_period");nativeState="OK";nativeReason="";
  }catch(Exception ex){nativeReason=ex.getMessage()==null?"ffmpeg self-test exited unsuccessfully":ex.getMessage();nativeState="UNAVAILABLE";probeAt=now+Policy.probeDelay(++nativeFailures);}
 }
 void wakeUploads(){synchronized(connected){connected.notifyAll();}}
 void watchNetwork(){ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);try{if(Build.VERSION.SDK_INT>=24){netCallback=new ConnectivityManager.NetworkCallback(){public void onAvailable(Network net){wakeUploads();}};cm.registerDefaultNetworkCallback(netCallback);}else{netReceiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){wakeUploads();}};registerReceiver(netReceiver,new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));}}catch(RuntimeException ex){b.log("Network events unavailable; polling");}}
 void waitNetwork(long ms){synchronized(connected){try{connected.wait(ms);}catch(InterruptedException ignored){}}}
 String tool(String... flags)throws Exception{List<String> a=new ArrayList<>();a.add(ff());Collections.addAll(a,flags);Process p=new ProcessBuilder(a).redirectErrorStream(true).start();StringBuilder out=new StringBuilder();try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){String l;while((l=r.readLine())!=null)if(out.length()<16384)out.append(l).append('\n');}if(p.waitFor()!=0)throw new IOException();return out.toString();}
 byte[] jpeg(Pool.Blob blob)throws Exception{Process p=new ProcessBuilder(ff(),"-hide_banner","-loglevel","quiet","-f","mpegts","-i","pipe:0","-frames:v","1","-c:v","mjpeg","-f","image2pipe","pipe:1").start();Thread writer=new Thread(()->{try(InputStream in=Pool.stream(Collections.singletonList(blob),0,blob.size);OutputStream o=p.getOutputStream()){byte[] a=new byte[32768];int n;while((n=in.read(a))>=0)o.write(a,0,n);}catch(IOException ignored){}});writer.start();ScheduledFuture<?> timer=supervisor.schedule(()->kill(p),10,TimeUnit.SECONDS);try(InputStream in=p.getInputStream()){byte[] a=new byte[2<<20];int len=0,k;while(len<a.length&&(k=in.read(a,len,a.length-len))>0)len+=k;if(len<4||len==a.length||a[0]!=(byte)255||a[1]!=(byte)216)throw new IOException();return Arrays.copyOf(a,len);}finally{timer.cancel(false);kill(p);writer.join(2000);}}
 int enabled(){int n=0;for(Config.Cam c:b.cfg.cameras)if(c.enabled)n++;return n;}
 int target(Media m){return Policy.clip(budget(),enabled(),m.kbps>0?m.kbps:m.cfg.maxBitrateKbps);}
 synchronized int maxCams(){int peak=1;Config conf=b.cfg;Media[] set=cams;for(int i=0;i<conf.cameras.length;i++)if(conf.cameras[i].enabled){Media m=i<set.length?set[i]:null;Measurement g=good[i];int rate=m!=null&&m.kbps>0?m.kbps:g!=null&&same(g.cfg,conf.cameras[i])?g.kbps:conf.cameras[i].maxBitrateKbps;peak=Math.max(peak,rate);}return Capacity.slots(totalRam,budget(),peak);}
 static boolean same(Config.Cam a,Config.Cam c){return a.enabled==c.enabled&&a.rtspUrl.equals(c.rtspUrl)&&a.enableAudio==c.enableAudio&&a.maxBitrateKbps==c.maxBitrateKbps&&a.allowOverCap==c.allowOverCap&&a.useHostname==c.useHostname;}
 void supervise()throws Exception{
  if(dead)return;long now=Media.now();startWorkers();nativeCheck(now);initCloud(now);metrics.checkpoint();
  for(Media m:cams)if(m!=null&&!m.stop&&!m.thread.isAlive()){m.restarts++;startCam(m);}
  boolean linked=cloud!=null&&"LINKED".equals(cloud.auth),on=online();
  for(Media m:cams)if(m!=null&&"RECORDING".equals(m.state)&&m.receivedAt>0&&now-m.receivedAt<=60000)camBeat=Math.max(camBeat,m.receivedAt);
  if(!linked||!on||enabled()==0||!"OK".equals(nativeState)){eligibleAt=now;}
  if(Policy.stale(on,linked,enabled()>0&&"OK".equals(nativeState),now,Math.max(eligibleAt,upBeat),Math.max(eligibleAt,spillBeat),Math.max(eligibleAt,camBeat))){
   b.log("Progress watchdog: scheduling process recovery");Boot.alarm(this,10000);android.os.Process.killProcess(android.os.Process.myPid());return;
  }
  publishHealth(now);
  if(web==null||!web.isAlive()){if(web!=null)web.stop();web=new Web(this);web.start(15000,false);}
  if(!nativeState.equals("OK")){Boot.alarm(this,60000);return;}
  int slots=maxCams();
  if(reload||rev!=b.revision||slots!=previousSlots){previousSlots=slots;long version;Config conf;synchronized(b){version=b.revision;conf=b.cfg;}boolean force=reload;reload=false;
   synchronized(gate){Media[] old=cams,set=new Media[conf.cameras.length];int count=0;
    for(int i=0;i<Math.max(old.length,set.length);i++){Media m=i<old.length?old[i]:null;Config.Cam c=i<set.length?conf.cameras[i]:null;boolean run=c!=null&&c.enabled&&++count<=slots;
     if(run&&!force&&m!=null&&same(m.cfg,c)){set[i]=m;continue;}
     if(m!=null){m.halt();retired.add(m);}if(run){Media next=new Media(this,i,c);restore(next);set[i]=next;startCam(next);}}
    cams=set;rev=version;}}
  for(Media m:cams)if(m!=null&&!m.reclaiming&&m.process!=null&&Media.now()-m.lastByte>15000){Process child=m.process;if(child!=null)kill(child);}Boot.alarm(this,60000);
 }
 List<Media> sources(){List<Media> all=new ArrayList<>(retired);Collections.addAll(all,cams);return all;}
 boolean refused(int id){int n=0;Config c=b.cfg;for(int i=0;i<=id&&i<c.cameras.length;i++)if(c.cameras[i].enabled)n++;return n>maxCams();}
 boolean window(){Calendar c=Calendar.getInstance();return Window.open(b.cfg.windows,c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE));}boolean online(){ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);NetworkInfo n=cm.getActiveNetworkInfo();return n!=null&&n.isConnected();}void checkWindow()throws IOException{if(dead||!window()||!online())throw new IOException("Paused");if(b.cfg.chargingOnly){Intent it=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(it==null||it.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)==0)throw new IOException("Charging required");}}
 static void sleep(long ms){try{Thread.sleep(ms);}catch(InterruptedException ignored){}}File[] files(){File[] fs=spool.listFiles((d,n)->n.matches("cam[1-8]_(?:unset|[0-9]{8}T[0-9]{6}Z)_[0-9]+\\.ts\\.[0-9]+"));if(fs==null)return new File[0];Arrays.sort(fs,(a,b)->Long.compare(a.lastModified(),b.lastModified()));return fs;}
 long duration(File f){return Long.parseLong(f.getName().substring(f.getName().lastIndexOf('.')+1));}
 synchronized void loss(long sec,String why){extraLost+=sec;lastLoss="Dropped "+sec+"s: "+why;b.log(lastLoss);}
 // Nested locks: gate -> Media -> Engine -> Blob/Pool. No filesystem or network calls under gate.
 final Object diskWriter=new Object();
 Media.Clip spilling;long forcedSeals,tailTrims;volatile long eligibleAt=Media.now();
 Media select(int own,boolean oldestGlobal,boolean force){
  long[] sizes=new long[8];Media[] owners=new Media[8];long[] times=new long[8];Arrays.fill(times,Long.MAX_VALUE);
  int q=0;for(Media m:sources())if(m!=null)synchronized(m){for(Media.Clip c:m.ready){q++;if(c==inflight)continue;sizes[c.cam]+=c.bytes;
   if(c.created<times[c.cam]){times[c.cam]=c.created;owners[c.cam]=m;}}}
  int id=Policy.victim(sizes,own);if(id<0)return null;
  if(oldestGlobal&&own<0)for(int i=0;i<8;i++)if(times[i]<times[id])id=i;
  boolean early=!b.cfg.windows.isEmpty()&&(!window()||q>1);
  return !force&&sizes[id]<=budget()/Math.max(1,enabled())&&pool.used()<budget()*(early?.70:.85)?null:owners[id];
 }
 Media.Clip take(Media m){if(m==null)return null;synchronized(m){Iterator<Media.Clip> it=m.ready.iterator();while(it.hasNext()){Media.Clip c=it.next();if(c!=inflight){it.remove();return c;}}}return null;}
 void writerReclaim(Media writer){synchronized(gate){boolean waited=spilling!=null;
  if(waited){try{gate.wait(200);}catch(InterruptedException ex){Thread.currentThread().interrupt();}if(pool.used()<budget())return;}
  Media.Clip c=take(select(waited?writer.id:-1,true,true));String reason="writer reclaimed READY";
  if(c==null&&select(-1,true,true)==null){Media best=null;long bytes=0;for(Media m:cams)if(m!=null&&m!=writer)synchronized(m){Media.Clip a=m.accumulating;if(a!=null&&Policy.accumulation(a.seconds,a.bytes,bytes)){bytes=a.bytes;best=m;}}
   if(best!=null)synchronized(best){if(best.accumulating!=null&&Policy.accumulation(best.accumulating.seconds,best.accumulating.bytes,0)){best.finish();c=take(best);forcedSeals++;reason="writer reclaimed peer accumulation";}}
  }
  if(c!=null){loss((long)Math.ceil(c.seconds),reason);c.release();}else synchronized(writer){writer.clearLive();tailTrims++;
   if(writer.accumulating!=null){Media.Clip tail=writer.accumulating;writer.accumulating=null;loss((long)Math.ceil(tail.seconds),"writer unsealed live tail");tail.release();}
   else lastLoss="Trimmed live references; no archived seconds discarded";}
 }}
 void pressure(){while(!dead){spillBeat=Media.now();File[] fs=files(),qs=quarantined();long bytes=0;String[] names=new String[qs.length];for(int i=0;i<qs.length;i++){bytes+=qs[i].length();names[i]=qs[i].getName();}quarantinedNames=names;
  long oldest=0;for(File f:fs){bytes+=f.length();long at=f.lastModified();if(at>0&&(oldest==0||at<oldest))oldest=at;}oldestDisk=oldest;spoolBytes=bytes;
  Media.Clip c;synchronized(gate){long day=System.currentTimeMillis()/86400000L;if(flashDay!=day){flash=0;flashDay=day;}
   Iterator<Media> it=retired.iterator();while(it.hasNext()){Media m=it.next();synchronized(m){if(!m.thread.isAlive()&&m.ready.isEmpty()){m.endRun();synchronized(this){extraLost+=(long)Math.ceil(m.lost);}it.remove();}}}
   int n=fs.length;for(Media m:sources())if(m!=null)synchronized(m){n+=m.ready.size();}queue=n;c=take(select(-1,false,false));spilling=c;}
  if(c!=null){boolean saved=false;try{synchronized(diskWriter){bytes=quarantineBytes();fs=files();for(File file:fs)bytes+=file.length();long cap=Math.min(b.cfg.spoolMB*1048576L,spool.getUsableSpace()/2);
   if(c.bytes<=cap){for(File f:fs){if(bytes+c.bytes<=cap)break;String name=f.getName();synchronized(gate){if(skipDisk.contains(name)||!active.add(name))continue;}
    try{long n=f.length();if(f.delete()){bytes-=n;loss(duration(f),"spool full");}}finally{synchronized(gate){active.remove(name);}}}
    if(bytes+c.bytes<=cap){File out=new File(spool,c.name+"."+(long)Math.ceil(c.seconds));store(c,out);out.setLastModified(c.created);saved=true;}}}}
   catch(IOException ex){error="Spill failed";}finally{synchronized(gate){if(!saved)loss((long)Math.ceil(c.seconds),"spill unavailable");c.release();spilling=null;gate.notifyAll();}}}
  sleep(1000);
 }}
 void store(Media.Clip c,File out)throws IOException{File tmp=new File(spool,out.getName()+".partial");try{try(FileOutputStream raw=new FileOutputStream(tmp);InputStream in=c.open(0,c.bytes)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))>=0){raw.write(buf,0,n);flash+=n;}raw.getFD().sync();}if(!tmp.renameTo(out))throw new IOException("rename failed");}finally{tmp.delete();}}
 File[] quarantined(){File[] f=spool.listFiles((d,n)->n.endsWith(".quarantine"));return f==null?new File[0]:f;}
 long quarantineBytes(){long n=0;for(File f:quarantined())n+=f.length();return n;}
 final Set<String> skipDisk=new HashSet<>();final Map<String,Media.Clip> memoryQuarantine=new LinkedHashMap<>();
 long quarantineDrops,quarantineDropSeconds;
 final Map<String,Integer> failures=new HashMap<>();
 String attempt(String name){Integer n=failures.get(name);int r=n==null?0:n/3;return r==0?name:name.substring(0,name.length()-3)+"_r"+r+".ts";}
 void uploads(){int rr=0;long retry=1000;while(!dead){upBeat=Media.now();Media source=null;Media.Clip c=null;File f=null;String original=null;try{Cloud cl=cloud;if(cl==null){sleep(1000);continue;}if(online())cl.tick();checkWindow();if(!"LINKED".equals(cl.auth)){sleep(1000);continue;}if(testPending){testPending=false;testResult="Running";try{testResult=cl.testUpload();}catch(Exception ex){testResult="Test failed";throw ex;}}if(cl.remaining<0||Media.now()-cl.quotaAt>=3600000)cl.quota();File[] fs=files();synchronized(gate){for(File candidate:fs)if(!active.contains(candidate.getName())&&!skipDisk.contains(candidate.getName())){f=candidate;break;}if(f!=null){active.add(f.getName());}else{Media[] arr=sources().toArray(new Media[0]);for(int i=0;i<arr.length;i++){int j=(rr+i)%arr.length;Media m=arr[j];if(m!=null)synchronized(m){c=m.ready.peek();if(c!=null){source=m;inflight=c;rr=j+1;break;}}}}}if(f!=null){final File ff=f;String n=f.getName();original=n.substring(0,n.lastIndexOf('.'));cl.upload(n.charAt(3)-'1',attempt(original),f.length(),(off,len)->{FileInputStream in=new FileInputStream(ff);try{in.getChannel().position(off);return in;}catch(IOException x){in.close();throw x;}});if(!f.delete())throw new IOException("Spool cleanup failed");}else if(c!=null){original=c.name;cl.upload(c.cam,attempt(original),c.bytes,c::open);synchronized(source){if(source.ready.remove(c))c.release();}}else{sleep(1000);continue;}lastUpload=Media.now();failures.remove(original);failed=false;retry=1000;cl.err="";
 }catch(Exception x){ if(original!=null&&("Remote name collision; local clip retained".equals(x.getMessage())||"Verification failed".equals(x.getMessage())||x instanceof Cloud.Failure&&((Cloud.Failure)x).code==409)){
 int n=failures.containsKey(original)?failures.get(original)+1:1;failures.put(original,n);if(n>=9){File out=new File(spool,original+".quarantine");boolean saved=f!=null&&f.renameTo(out);
  if(f==null&&c!=null&&c.bytes<=b.cfg.spoolMB*1048576L-spoolBytes)try{synchronized(diskWriter){long used=quarantineBytes();for(File file:files())used+=file.length();if(used+c.bytes<=b.cfg.spoolMB*1048576L){store(c,out);saved=true;}}}catch(IOException ex){error="Quarantine spill unavailable";}
  synchronized(gate){if(f!=null&&!saved)skipDisk.add(f.getName());
   if(c!=null)synchronized(source){if(source.ready.remove(c)){if(saved)c.release();else holdQuarantine(c);}}failures.remove(original);}
  b.log("Quarantined "+original);
 }retry=1000;continue;}
 failed=true;Cloud cl=cloud;if(cl!=null){String s=x.getMessage();cl.err=x instanceof Cloud.Failure?"HTTP "+((Cloud.Failure)x).code:"QUOTA_BLOCKED".equals(s)?s:"Upload/account unavailable or policy paused";}long wait=x instanceof Cloud.Failure?((Cloud.Failure)x).retry:0;if(wait>0){long until=Media.now()+Math.max(wait,retry);while(!dead&&Media.now()<until){upBeat=Media.now();sleep(Math.min(30000,Math.max(1,until-upBeat)));}}else waitNetwork(retry);retry=Math.min(60000,retry*2);}finally{synchronized(gate){if(c!=null){inflight=null;}if(f!=null)active.remove(f.getName());}}}}
 void holdQuarantine(Media.Clip c){memoryQuarantine.put(c.name,c);for(;;){int count=0;long bytes=0;for(Media.Clip q:memoryQuarantine.values()){if(q.cam==c.cam)count++;bytes+=q.bytes;}
  if(!Policy.evict(count,bytes,budget()))return;Iterator<Media.Clip> it=memoryQuarantine.values().iterator();while(it.hasNext()){Media.Clip q=it.next();if(count>2&&q.cam!=c.cam)continue;it.remove();long sec=(long)Math.ceil(q.seconds);loss(sec,"RAM quarantine cap");quarantineDrops++;quarantineDropSeconds+=sec;q.release();break;}}}
 JsonObject status(){Config conf=b.cfg;Media[] current=cams;String ffmpeg=nativeState;JsonObject o=new JsonObject();o.addProperty("appVersion",BuildConfig.VERSION_NAME);o.addProperty("ffmpeg",ffmpeg);o.addProperty("ffmpegReason",nativeReason);o.addProperty("uploaderRestarts",upRestarts);o.addProperty("spillerRestarts",spillRestarts);o.addProperty("admission",enabled()>maxCams()?"REFUSED_RAM: insufficient pool/physical RAM at measured or configured TS rate":"Within RAM limit");o.addProperty("error",error);o.addProperty("lastLoss",lastLoss);o.addProperty("testUpload",testResult);o.addProperty("flashBytesWrittenToday",flash);o.addProperty("spoolBytes",spoolBytes);o.addProperty("uploadQueueDepth",queue);o.addProperty("ramUsed",pool.used());o.addProperty("ramBudget",(long)pool.limit*Pool.BLOCK);o.addProperty("maxCameras",maxCams());Cloud cl=cloud;o.addProperty("auth",cl==null?(reauth?"REAUTH_REQUIRED":"UNAVAILABLE"):cl.auth);o.addProperty("lastUploadError",cl==null?error:cl.err);o.addProperty("vaultWarning",cl!=null&&cl.v.fallback?"Token key stored in mode-0600 private file instead of Android Keystore":"");o.addProperty("RECYCLE_BIN_COUNTS",cl!=null&&cl.recycle);o.addProperty("quotaMessage",cl!=null&&cl.recycle?"Quota not recovered after deletion. Empty the OneDrive recycle bin.":"");JsonArray quarantine=new JsonArray();synchronized(gate){o.addProperty("ramQuarantineClips",memoryQuarantine.size());long qb=0;for(Media.Clip q:memoryQuarantine.values())qb+=q.bytes;o.addProperty("ramQuarantineBytes",qb);o.addProperty("quarantineDrops",quarantineDrops);o.addProperty("quarantineDroppedSeconds",quarantineDropSeconds);o.addProperty("peerAccumulationsReclaimed",forcedSeals);o.addProperty("liveTailsTrimmed",tailTrims);for(String name:quarantinedNames)quarantine.add(name);for(String n:memoryQuarantine.keySet())quarantine.add(n+" (RAM only)");for(String n:skipDisk)quarantine.add(n);}o.add("quarantined",quarantine);long lost=lostSeconds();JsonArray ca=new JsonArray();int total=0;boolean measured=true,over=false;for(int i=0;i<conf.cameras.length;i++){Media m=i<current.length?current[i]:null;Config.Cam c=conf.cameras[i];JsonObject v=new JsonObject();v.addProperty("id",i+1);v.addProperty("enabled",c.enabled);v.addProperty("state",m==null?(!c.enabled?"INACTIVE":!"OK".equals(ffmpeg)?"WAITING_FOR_FFMPEG":refused(i)?"REFUSED_RAM":"STARTING"):m.state);int rate=m==null?0:Math.max(m.kbps,Math.max(m.dayRate,m.nightRate));if(c.enabled){total+=rate==0?c.maxBitrateKbps:rate;measured&=rate>0;over|=rate>c.maxBitrateKbps||(m!=null&&(m.width>1280||m.height>720));}int planned=rate>0?rate:c.maxBitrateKbps;int enabled=0;for(Config.Cam other:conf.cameras)if(other.enabled)enabled++;v.addProperty("p95Kbps",rate);v.addProperty("plannedGBPerDay",c.enabled?planned*.0108:0);v.addProperty("plannedRamMinutes",c.enabled?(pool.limit*(double)Pool.BLOCK/Math.max(1,enabled))/(planned*125.*60):0);if(m!=null){v.addProperty("resolution",m.width+"x"+m.height);v.addProperty("video",m.video);v.addProperty("fps",m.fps);v.addProperty("dayP95Kbps",m.dayRate);v.addProperty("nightP95Kbps",m.nightRate);v.addProperty("gopWarning",Media.now()-m.lastKey>10000);v.addProperty("audio",m.audio);v.addProperty("restartCount",m.restarts);v.addProperty("view",m.video.equals("hevc")?"VIEW_UNSUPPORTED_CODEC":"AUTO");}ca.add(v);}o.add("cameras",ca);o.addProperty("droppedSeconds",lost);double gb=total*.0108,up=cl==null?0:cl.uplink,hours=total==0||cl==null||cl.remaining<0?-1:cl.remaining/(total*125.*3600);int gap=cachedGap;if(planRev!=b.revision||Media.now()-planAt>=3600000){gap=0;int run=0;boolean[] open=new boolean[1440];for(int i=0;i<1440;i++)open[i]=Window.open(conf.windows,i);for(int i=0;i<2880;i++){run=open[i%1440]?0:run+1;gap=Math.max(gap,run);}cachedGap=gap;planRev=b.revision;planAt=Media.now();}long need=total*125L*gap*60;o.addProperty("GBperDay",gb);o.addProperty("estimatedNormalFlashGBperDay",total*125.0*60*(1440-openMinutes())/1e9);o.addProperty("closedWindowBytes",need);o.addProperty("measuredUplinkKbps",up);o.addProperty("neededUplinkKbps",total*2);o.addProperty("freeQuotaHours",hours);o.addProperty("verdict",over||total*125L*600>(long)pool.limit*Pool.BLOCK||need>conf.spoolMB*1048576L||up>0&&up<total*2||hours>=0&&hours<6?"INFEASIBLE":!measured||up==0||hours<0||total==0?"UNMEASURED":"FEASIBLE");return o;}
 JsonObject health(){
  long now=Media.now(),wall=System.currentTimeMillis(),oldest=oldestDisk;
  Cloud cl=cloud;String auth=cl==null?(reauth?"REAUTH_REQUIRED":"UNAVAILABLE"):cl.auth;
  boolean onlineLinked="LINKED".equals(auth)&&online();JsonArray reasons=new JsonArray();JsonObject cameras=new JsonObject();
  Config conf=b.cfg;Media[] running=cams;boolean missing=false;int target=0;
  for(int i=0;i<conf.cameras.length;i++){
   Media m=i<running.length?running[i]:null;boolean on=conf.cameras[i].enabled;
   String state=m!=null?m.state:on&&refused(i)?"REFUSED_RAM":"INACTIVE";
   if(on&&!"RECORDING".equals(state)){missing=true;reasons.add("cam"+(i+1)+": "+state);}
   if(on)target=Math.max(target,m==null?Policy.clip(budget(),enabled(),conf.cameras[i].maxBitrateKbps):target(m));
   JsonObject c=new JsonObject();c.addProperty("state",state);c.addProperty("lastByteAgeSec",m==null||m.receivedAt==0?-1:(now-m.receivedAt)/1000);
   c.addProperty("restartCount",m==null?0:m.restarts);cameras.add(Integer.toString(i+1),c);
  }
  synchronized(gate){if(spilling!=null&&(oldest==0||spilling.created<oldest))oldest=spilling.created;
   for(Media m:sources())if(m!=null)synchronized(m){for(Media.Clip c:m.ready)if(oldest==0||c.created<oldest)oldest=c.created;}}
  long age=oldest==0?0:Math.max(0,wall-oldest)/1000,uploadAge=lastUpload<0?-1:(now-lastUpload)/1000;
  long observed=lastUpload<0?(now-eligibleAt)/1000:uploadAge;
  if(age>1800)reasons.add("Backlog exceeds 30 minutes");if(onlineLinked&&target>0&&observed>2L*target)reasons.add("No recent verified upload");
  if("REAUTH_REQUIRED".equals(auth))reasons.add(auth);if(!"OK".equals(nativeState))reasons.add(nativeReason);
  String state=Policy.health("REAUTH_REQUIRED".equals(auth)||!"OK".equals(nativeState),missing,age,observed,target,onlineLinked&&target>0);
  JsonObject h=new JsonObject();h.addProperty("state",state);h.add("reasons",reasons);h.addProperty("lastUploadSuccessAgeSec",uploadAge);
  h.addProperty("oldestReadyClipAgeSec",age);h.add("perCamera",cameras);h.addProperty("auth",auth);h.addProperty("spoolBytes",spoolBytes);h.addProperty("droppedSeconds",lostSeconds());return h;
 }
 void publishHealth(long now){
  if(lastNotice>=0&&now-lastNotice<60000)return;lastNotice=now;JsonObject h=health();String text=Cloud.str(h,"state")+" | "+Cloud.str(h,"auth")+" | backlog "+Cloud.str(h,"oldestReadyClipAgeSec")+"s";
  Notification.Builder n=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"core"):new Notification.Builder(this);
  ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(41,n.setContentTitle("RTSP Admin").setContentText(text).setOnlyAlertOnce(true).setSmallIcon(android.R.drawable.presence_video_online).build());
  if(lastSummary<0||now-lastSummary>=300000){b.log(text+" | "+h.get("reasons"));lastSummary=now;}
 }
 long lostSeconds(){synchronized(gate){long n=extraLost;for(Media m:sources())if(m!=null)n+=(long)Math.ceil(m.lost);return n;}}
 int openMinutes(){String w=b.cfg.windows;if(w.isEmpty())return 1440;int n=0;for(int i=0;i<1440;i++)if(Window.open(w,i))n++;return n;}
 public int onStartCommand(Intent i,int flags,int id){return START_STICKY;}public IBinder onBind(Intent i){return null;}public void onTaskRemoved(Intent i){Boot.alarm(this,5000);}public void onDestroy(){dead=true;try{if(netCallback!=null)((ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCallback);if(netReceiver!=null)unregisterReceiver(netReceiver);}catch(RuntimeException ignored){}if(web!=null)web.stop();for(Media m:cams)if(m!=null)m.halt();if(cloud!=null)cloud.http.dispatcher().cancelAll();supervisor.shutdownNow();snap.shutdownNow();if(uploader!=null)uploader.interrupt();if(spiller!=null)spiller.interrupt();if(wifi!=null&&wifi.isHeld())wifi.release();if(wake!=null&&wake.isHeld())wake.release();super.onDestroy();}
}
