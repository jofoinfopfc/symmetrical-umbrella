package com.odrtsp.admin;
import java.io.*;import java.util.*;
final class Ts {
 interface Sink{void packet(byte[] p)throws Exception;}
 long desync;void pump(InputStream in,Sink sink)throws Exception{byte[] buf=new byte[188*257],pkt=new byte[188];int used=0;boolean sync=false;for(;;){int n=in.read(buf,used,buf.length-used);if(n<0)return;used+=n;int i=0;while(used-i>=(sync?188:377)){if(buf[i]!=0x47||(!sync&&(buf[i+188]!=0x47||buf[i+376]!=0x47))){i++;desync++;sync=false;continue;}sync=true;System.arraycopy(buf,i,pkt,0,188);sink.packet(pkt);i+=188;}System.arraycopy(buf,i,buf,0,used-i);used-=i;}}
 int pmt=-1,video=-1;byte[] pat,table;boolean hevc;
 final Psi patIn=new Psi(),pmtIn=new Psi();final PesClock clock=new PesClock();long keyPts=-1;
 boolean inspect(byte[] p){int pid=((p[1]&31)<<8)|(p[2]&255),af=(p[3]>>4)&3;boolean start=(p[1]&64)!=0,adapt=(af&2)!=0;int pos=adapt?5+(p[4]&255):4;
 if((p[1]&128)!=0||(af&1)==0||pos>=188)return false;
 if(pid==video){long pts=start?clock.update(p,pos):-1;boolean key=start&&adapt&&(p[4]&255)>0&&(p[5]&64)!=0;if(key)keyPts=pts;return key;}
 if(pid!=0&&pid!=pmt)return false;Psi input=pid==0?patIn:pmtIn;byte[] t=input.accept(p,pos,start,pid);if(t==null)return false;int end=t.length-4;
 if(pid==0&&t[0]==0){for(int j=8;j+4<=end;j+=4)if(t[j]!=0||t[j+1]!=0){int id=((t[j+2]&31)<<8)|(t[j+3]&255);if(id!=pmt){video=-1;table=null;}pmt=id;pat=input.packets;break;}}
 else if(pid==pmt&&t[0]==2&&end>=12){int j=12+(((t[10]&15)<<8)|(t[11]&255));while(j+5<=end){int kind=t[j]&255;if(kind==27||kind==36){video=((t[j+1]&31)<<8)|(t[j+2]&255);hevc=kind==36;table=input.packets;break;}j+=5+(((t[j+3]&15)<<8)|(t[j+4]&255));}}return false;}
}
