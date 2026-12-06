package com.odrtsp.admin;
/** Converts the 33-bit MPEG presentation and decode clocks into per-session timelines. */
final class PesClock {
    static final long MASK=(1L<<33)-1, HALF=1L<<32;
    private long lastPts=-1,lastDts=-1;
    long pts=-1,dts=-1,discontinuities;
    static long read(byte[] b,int at,int tag){
        if(at<0 || at+5>b.length || ((b[at]&255)>>>4)!=tag || (b[at]&b[at+2]&b[at+4]&1)==0)return -1;
        return ((long)(b[at]&14)<<29)|((long)(b[at+1]&255)<<22)|((long)(b[at+2]&254)<<14)|((long)(b[at+3]&255)<<7)|((b[at+4]&254)>>>1);
    }
    static long delta(long a,long b){return ((a-b+HALF)&MASK)-HALF;}
    long update(byte[] b,int off){
        if(off<0||off+14>b.length||b[off]!=0||b[off+1]!=0||b[off+2]!=1)return -1;
        int f=(b[off+7]&192)>>>6, len=b[off+8]&255;
        if(f<2||len<5)return -1;long p=read(b,off+9,f),d=f==3&&len>=10?read(b,off+14,1):p;
        if(p<0||d<0)return -1;
        long dp=lastPts<0?0:delta(p,lastPts),dd=lastDts<0?0:delta(d,lastDts);
        if(lastDts>=0&&(dd<0||dd>90000L*30))discontinuities++;
        pts=lastPts<0?p:pts+dp;dts=lastDts<0?d:dts+dd;lastPts=p;lastDts=d;return pts;
    }
}
