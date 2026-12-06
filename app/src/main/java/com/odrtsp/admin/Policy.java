package com.odrtsp.admin;

import java.security.GeneralSecurityException;
import javax.crypto.BadPaddingException;

final class Policy {
 static class MissingAlias extends GeneralSecurityException {}
 static class WrapPadding extends GeneralSecurityException { WrapPadding(BadPaddingException x){super(x);} }
 static boolean corrupt(Throwable x,int spacedFailures){return x instanceof MissingAlias || x instanceof WrapPadding && spacedFailures>=3;}
 static long delay(int n){return new long[]{30000,60000,120000,300000,600000}[Math.max(0,Math.min(4,n-1))];}
 static boolean fallback(int starts,int attempts){return starts>=2&&attempts>=5;}
 static boolean quotaDue(long now,long fetched,long remaining,long size){return remaining<3*size||now-fetched>=3600000;}
 static int clip(long budget,int enabled,int kbps){return (int)Math.max(30,Math.min(600,budget/(250L*Math.max(1,enabled)*Math.max(1,kbps))));}
 static boolean seal(double seconds,long bytes,int target,boolean pressure,boolean flush){
  return seconds>=30&&(pressure?bytes>=1048576:seconds>=target||flush&&seconds>=120);
 }
 static int victim(long[] bytes,int own){if(own>=0)return bytes[own]>0?own:-1;int v=-1;for(int i=0;i<bytes.length;i++)if(bytes[i]>0&&(v<0||bytes[i]>bytes[v]))v=i;return v;}
 static boolean accumulation(double sec,long bytes,long best){return sec>=30&&bytes>=1048576&&bytes>best;}
 static boolean stale(boolean online,boolean linked,boolean enabled,long now,long upload,long spill,long camera){return online&&linked&&enabled&&now-Math.min(upload,Math.min(spill,camera))>=300000;}
 static long probeDelay(int failures){return failures>=3?300000:15000;}
 static boolean evict(int count,long bytes,long budget){return count>2||bytes>budget/4;}
 static String health(boolean down,boolean missing,long backlog,long uploadAge,int target,boolean linkedOnline){return down?"DOWN":missing||backlog>1800||linkedOnline&&uploadAge>2L*target?"DEGRADED":"OK";}
}
