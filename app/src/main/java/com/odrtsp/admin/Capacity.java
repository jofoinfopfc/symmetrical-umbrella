package com.odrtsp.admin;

final class Capacity {
 private Capacity(){}
 static int slots(long totalRam){return (int)Math.max(1,Math.min(8,(totalRam-128L*1048576)/250000000L));}
 // Reserve half the pool for READY/in-flight and allow for block rounding and live tails.
 static int slots(long ram,long budget,int kbps){long per=2L*Pool.BLOCK+Math.max(Pool.BLOCK,30L*125*Math.max(1,kbps));return (int)Math.min(slots(ram),budget/2/per);}
 static long retention(long userMiB,long quota,int enabled,boolean recycle){
  return Math.min(userMiB*1048576L,(long)(quota*(recycle?.65:.80))/Math.max(1,enabled));
 }
 static boolean high(int tsKbps,int cap){return tsKbps*100L>cap*115L;}
 static boolean fresh(long now,long measured){return measured>=0&&now>=measured&&now-measured<86400000;}
}
