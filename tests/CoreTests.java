package com.odrtsp.admin;
import java.io.*;import java.util.*;
public class CoreTests {
 static int tests;static void check(boolean b){tests++;if(!b)throw new AssertionError("check "+tests);}static void invalid(Runnable r){try{r.run();}catch(IllegalArgumentException expected){check(true);return;}throw new AssertionError("accepted invalid input");}
 static void budgetPressure()throws Exception{
  final Pool pool=new Pool(2L*Pool.BLOCK);final Pool.Writer writer=pool.new Writer();
  byte[] payload=new byte[Pool.BLOCK];ArrayDeque<Pool.Blob> queue=new ArrayDeque<>();int[] lost={0};
  for(int i=0;i<16;i++){int before=lost[0];Arrays.fill(payload,(byte)i);
   check(writer.append(payload,()->{queue.remove().release();lost[0]+=2;}));queue.add(writer.seal());
   check(lost[0]==before+(i>=2?2:0));check(pool.used()<=2L*Pool.BLOCK);
  }
  int[] retries={0};check(!writer.append(new byte[188],()->{retries[0]++;}));check(retries[0]==1);
  while(!queue.isEmpty())queue.remove().release();check(pool.used()==0);
  check(writer.append(payload,()->{throw new AssertionError("unnecessary reclaim");}));writer.close();check(pool.used()==0);
  // Retry in the middle of an append must not duplicate its prefix.
  Pool.Writer split=pool.new Writer();split.put(payload);Pool.Blob victim=split.seal();split.put(new byte[Pool.BLOCK-2]);Pool.Blob prefix=split.seal();
  check(split.append(new byte[]{3,4,5,6},victim::release));Pool.Blob suffix=split.seal();check(suffix.size==4);
  try(InputStream in=Pool.stream(Collections.singletonList(suffix),0,4)){for(int n=3;n<=6;n++)check(in.read()==n);}
  prefix.release();suffix.release();split.close();check(pool.used()==0);
 }
 static void restartFixture(File file)throws Exception{
  // Isolate the admission/cutter portion of restart latency, not RTSP negotiation or wall clock.
  Ts cutter=new Ts();long[] first={-1},resume={-1};boolean cached=Capacity.fresh(120000,60000);
  try(InputStream in=new BufferedInputStream(new FileInputStream(file))){cutter.pump(in,packet->{
   boolean key=cutter.inspect(packet);if(first[0]<0&&cutter.clock.pts>=0)first[0]=cutter.clock.pts;
   if(cached&&key&&resume[0]<0&&cutter.keyPts>=0)resume[0]=cutter.keyPts;
  });}check(first[0]>=0&&resume[0]>=first[0]&&resume[0]-first[0]<=450000);
 }
 // One virtual hour: real Pool allocations, one 2s TS payload per tick, half-rate consumer.
 static void slowConsumer()throws Exception{
  Pool p=new Pool(4L*Pool.BLOCK);Pool.Writer w=p.new Writer();ArrayDeque<Pool.Blob> ready=new ArrayDeque<>();byte[] packet=new byte[64000];int[] lost={0};int seconds=0;
  for(int t=2;t<=3600;t+=2){check(w.append(packet,()->{if(!ready.isEmpty()){ready.remove().release();lost[0]++;}}));seconds+=2;
   if(Policy.seal(seconds,32000L*seconds,40,p.used()>=.85*4*Pool.BLOCK,false)){check(seconds>=30);ready.add(w.seal());seconds=0;}
   if(t%80==0&&!ready.isEmpty())ready.remove().release();check(p.used()<=4L*Pool.BLOCK);
   // Slices share blocks. As in the spill worker, shed whole READY clips before hitting the ceiling.
   while(p.used()>=3L*Pool.BLOCK&&!ready.isEmpty()){ready.remove().release();lost[0]++;}
  }
  w.close();while(!ready.isEmpty())ready.remove().release();check(lost[0]>0&&p.used()==0);
 }
 static void hardening()throws Exception{
  Throwable[] transientErrors={new java.security.KeyStoreException(),new java.security.ProviderException(),new IOException(),new java.security.UnrecoverableKeyException(),new javax.crypto.AEADBadTagException(),new javax.crypto.BadPaddingException()};
  for(Throwable x:transientErrors)for(int count=1;count<=6;count++)check(!Policy.corrupt(x,count));
  for(int count=1;count<=4;count++)check(Policy.corrupt(new Policy.WrapPadding(new javax.crypto.BadPaddingException()),count)==(count>=3));
  check(Policy.corrupt(new Policy.MissingAlias(),0));long[] waits={30000,60000,120000,300000,600000,600000};for(int i=0;i<waits.length;i++)check(Policy.delay(i+1)==waits[i]);
  check(!Policy.fallback(1,9)&&!Policy.fallback(2,4)&&Policy.fallback(2,5));
  int[][] expected={{250,125},{600,351},{600,600}};long[] budgets={64000000L,180000000L,1000000000L};
  for(int i=0;i<3;i++)for(int k=0;k<2;k++)check(Policy.clip(budgets[i],4,256<<k)==expected[i][k]);
  check(Capacity.slots(4L<<30,64L<<20,256)<=3);check(Capacity.slots(4L<<30,64L<<20,40000)==0);
  check(!Policy.quotaDue(1000,0,3000,1000)&&Policy.quotaDue(1000,0,2999,1000)&&Policy.quotaDue(3600000,0,3000,1000));
  int seconds=0,clips=0;for(int i=0;i<1800;i++){seconds+=2;if(Policy.seal(seconds,seconds*32000L,250,true,false)){check(seconds>=30&&seconds*32000L>=1048576);clips++;seconds=0;}}check(clips>0);
  check(Policy.victim(new long[]{0,2,10},-1)==2);check(Policy.victim(new long[]{0,2,10},1)==1);check(Policy.victim(new long[]{0},-1)==-1);
  check(!Policy.accumulation(29,2000000,0)&&!Policy.accumulation(30,400000,0)&&Policy.accumulation(30,2000000,1000000));
  check(Policy.stale(true,true,true,300000,300000,0,300000));check(!Policy.stale(true,true,true,299999,0,1,1));check(!Policy.stale(false,true,true,400000,0,0,0));
  check(Policy.probeDelay(2)==15000&&Policy.probeDelay(3)==300000);check(Policy.evict(3,1,64)&&Policy.evict(1,17,64)&&!Policy.evict(2,16,64));
  check(Policy.health(false,false,1800,60,30,true).equals("OK"));check(Policy.health(false,false,1801,0,30,false).equals("DEGRADED"));check(Policy.health(false,false,0,61,30,true).equals("DEGRADED"));check(Policy.health(true,true,1,2,30,true).equals("DOWN"));
 }
 public static void main(String[] args)throws Exception{
 check(Capacity.slots(1000000000L)==3);check(Capacity.slots(1L<<30)==3);check(Capacity.slots(8L<<30)==8);
 check(Capacity.retention(4096,5000000000L,4,false)==1000000000L);check(Capacity.retention(4096,5000000000L,4,true)==812500000L);check(Capacity.retention(100,5000000000L,1,false)==100L*1048576);
 check(!Capacity.high(460,400));check(Capacity.high(461,400));check(Capacity.fresh(86400000,1));check(!Capacity.fresh(86400000,0));check(!Capacity.fresh(0,-1));
 if(args.length==1)restartFixture(new File(args[0]));
 hardening();slowConsumer();budgetPressure();check(Window.open("",120));check(Window.open("00:00-00:00",432));check(Window.open("23:00-07:00",1380));check(!Window.open("23:00-07:00",420));check(Window.open("23:00-07:00",0));check(!Window.open("23:00-07:00",1379));check(Window.open("01:00-02:00,13:00-14:00",810));invalid(()->Window.open("24:00-00:00",0));invalid(()->Window.open("00:00-01:00,",0));
 check(Arrays.equals(Window.range(null,10),new long[]{0,9}));check(Arrays.equals(Window.range("bytes=-3",10),new long[]{7,9}));check(Arrays.equals(Window.range("bytes=5-100",10),new long[]{5,9}));invalid(()->Window.range("bytes=10-",10));invalid(()->Window.range("bytes=1-0",10));invalid(()->Window.range("bytes=0-0,2-2",10));
 Pool pool=new Pool(Pool.BLOCK);Pool.Writer w=pool.new Writer();byte[] p=new byte[188];Arrays.fill(p,(byte)65);w.put(p);Pool.Blob blob=w.seal();InputStream in=Pool.stream(Collections.singletonList(blob),10,10);blob.release();w.close();check(pool.used()==Pool.BLOCK);try{pool.get();throw new AssertionError();}catch(IOException expected){check(true);}for(int i=0;i<10;i++)check(in.read()==65);check(in.read()==-1);in.close();in.close();check(pool.used()==0);
 Ts ts=new Ts();byte[] stream=new byte[4+188*5];for(int i=0;i<5;i++)stream[4+188*i]=0x47;int[] got={0};ts.pump(new ByteArrayInputStream(stream),a->{check(a[0]==0x47);got[0]++;});check(got[0]==5&&ts.desync==4);
 byte[] pat=new byte[188];pat[0]=71;pat[1]=64;pat[3]=16;pat[6]=(byte)176;pat[7]=13;pat[14]=1;pat[15]=(byte)225;pat[16]=0;ts.inspect(pat);check(ts.pmt==256&&ts.pat!=null);byte[] pmt=new byte[188];pmt[0]=71;pmt[1]=65;pmt[3]=16;pmt[5]=2;pmt[6]=(byte)176;pmt[7]=18;pmt[17]=27;pmt[18]=(byte)225;pmt[19]=1;ts.inspect(pmt);check(ts.video==257&&ts.table!=null);byte[] key=new byte[188];key[0]=71;key[1]=65;key[2]=1;key[3]=48;key[4]=1;key[5]=64;check(ts.inspect(key));key[5]=0;check(!ts.inspect(key));check(PesClock.delta(5,(1L<<33)-5)==10);check(PesClock.delta(0,900)==-900);
 byte[] section=new byte[210];section[0]=2;section[1]=(byte)176;section[2]=(byte)207;byte[] many=Psi.packetize(section,256,1);Psi psi=new Psi();check(psi.accept(Arrays.copyOfRange(many,0,188),4,true,256)==null);check(Arrays.equals(psi.accept(Arrays.copyOfRange(many,188,376),4,false,256),section));
 System.out.println(tests+" checks passed");}
}
