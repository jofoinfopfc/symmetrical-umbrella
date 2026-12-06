package com.odrtsp.admin;
import java.io.*;import java.nio.*;import java.util.*;
/** Writer owns one reference to the append-only tail. Readers see only sealed intervals. */
final class Pool {
 static final int BLOCK=4<<20;final int limit;int allocated;final ArrayDeque<Block> spare=new ArrayDeque<>(); Pool(long budget){limit=(int)(budget/BLOCK);}
 static class Block {final ByteBuffer data=ByteBuffer.allocateDirect(BLOCK);int refs;}
 synchronized Block get()throws IOException{Block b=spare.poll();if(b==null){if(allocated>=limit)throw new IOException("budget");try{b=new Block();allocated++;}catch(OutOfMemoryError e){throw new IOException("native memory");}}b.refs=1;return b;} synchronized void pin(Block b){if(b.refs<=0)throw new IllegalStateException();b.refs++;}synchronized void drop(Block b){if(--b.refs==0)spare.add(b);else if(b.refs<0)throw new IllegalStateException();} synchronized long used(){return (long)(allocated-spare.size())*BLOCK;}
 static class Slice {final Block b;final int start;int len;Slice(Block b,int s){this.b=b;start=s;}}
 interface Reclaim { void run(); }
 final class Writer {
 boolean append(byte[] data, Reclaim reclaim){
  try{put(data,reclaim);return true;}catch(IOException full){close();return false;}
 }
 Block tail;int pos;List<Slice> parts=new ArrayList<>();void put(byte[] data)throws IOException{put(data,null);}void put(byte[] data,Reclaim reclaim)throws IOException{int p=0;while(p<data.length){if(tail==null||pos==BLOCK){if(tail!=null){drop(tail);tail=null;}try{tail=get();}catch(IOException full){if(reclaim==null)throw full;reclaim.run();tail=get();}pos=0;}Slice s=parts.isEmpty()?null:parts.get(parts.size()-1);if(s==null||s.b!=tail){s=new Slice(tail,pos);pin(tail);parts.add(s);}int n=Math.min(BLOCK-pos,data.length-p);((Buffer)tail.data).position(pos);tail.data.put(data,p,n);pos+=n;p+=n;s.len+=n;}}Blob seal(){Blob b=new Blob(parts);parts=new ArrayList<>();return b;}void close(){seal().release();if(tail!=null)drop(tail);tail=null;}}
 final class Blob {final List<Slice> parts;final long size;int owners=1;Blob(List<Slice> p){parts=p;long n=0;for(Slice s:p)n+=s.len;size=n;}synchronized Blob retain(){if(owners<=0)throw new IllegalStateException();owners++;return this;}synchronized void release(){if(--owners==0)for(Slice s:parts)drop(s.b);else if(owners<0)throw new IllegalStateException();}}
 static InputStream stream(List<Pool.Blob> blobs,long start,long count){final List<Slice> slices=new ArrayList<>();for(Blob b:blobs){b.retain();slices.addAll(b.parts);}return new InputStream(){int i;long off=start,left=count;boolean closed;public int read(byte[] b,int p,int n){if(n==0)return 0;if(closed||left==0)return -1;while(i<slices.size()){Slice s=slices.get(i);if(off>=s.len){off-=s.len;i++;continue;}int k=(int)Math.min(left,Math.min(n,s.len-off));ByteBuffer v=s.b.data.asReadOnlyBuffer();((Buffer)v).limit(s.start+s.len);((Buffer)v).position(s.start+(int)off);v.get(b,p,k);off+=k;left-=k;return k;}return -1;}public int read(){byte[] b=new byte[1];return read(b,0,1)<0?-1:b[0]&255;}public void close(){if(!closed){closed=true;for(Blob b:blobs)b.release();}}};}
}
