package com.odrtsp.admin;
import java.util.Arrays;
/** Bounded assembler for the single-program tables emitted by our own muxer. */
final class Psi {
    private final byte[] work=new byte[1024];
    private int fill,needed=-1,next=-1; private boolean active;
    byte[] packets;
    byte[] accept(byte[] p,int off,boolean start,int pid){
        int cc=p[3]&15;
        if(start){int pointer=p[off]&255;off+=1+pointer;fill=0;needed=-1;active=off<188;}else if(cc!=next)active=false;
        next=(cc+1)&15;if(!active)return null;
        while(off<188){if(fill>=work.length){active=false;return null;}work[fill++]=p[off++];
            if(fill==3){needed=3+((work[1]&15)<<8)+(work[2]&255);if(needed<12||needed>1024){active=false;return null;}}
            if(fill==needed){active=false;byte[] data=Arrays.copyOf(work,fill);packets=packetize(data,pid,cc);return data;}
        }return null;
    }
    static byte[] packetize(byte[] table,int pid,int lastCc){
        int count=(table.length+1+183)/184;byte[] out=new byte[count*188];Arrays.fill(out,(byte)255);int pos=0;
        for(int i=0;i<count;i++){int h=i*188;out[h]=71;out[h+1]=(byte)((pid>>>8)|(i==0?64:0));out[h+2]=(byte)pid;out[h+3]=(byte)(16|((lastCc-count+1+i)&15));int j=h+4;if(i==0)out[j++]=0;int n=Math.min(h+188-j,table.length-pos);System.arraycopy(table,pos,out,j,n);pos+=n;}return out;
    }
}
