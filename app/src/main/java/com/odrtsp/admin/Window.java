package com.odrtsp.admin;
final class Window {
 static boolean open(String s,int now){if(s==null)throw new IllegalArgumentException();if(s.trim().isEmpty())return true;boolean result=false;for(String w:s.split(",",-1)){String[] p=w.trim().split("-",-1);if(p.length!=2)throw new IllegalArgumentException();int a=time(p[0]),b=time(p[1]);result|=a==b||(a<b?now>=a&&now<b:now>=a||now<b);}return result;}
 static int time(String s){if(!s.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))throw new IllegalArgumentException();return Integer.parseInt(s.substring(0,2))*60+Integer.parseInt(s.substring(3));}
 static long[] range(String h,long size){if(size<=0)throw new IllegalArgumentException();if(h==null)return new long[]{0,size-1};if(!h.matches("bytes=(?:[0-9]+-[0-9]*|-[0-9]+)"))throw new IllegalArgumentException();String[] p=h.substring(6).split("-",-1);long a,b;if(p[0].isEmpty()){long n=Long.parseLong(p[1]);if(n==0)throw new IllegalArgumentException();a=Math.max(0,size-n);b=size-1;}else{a=Long.parseLong(p[0]);b=p[1].isEmpty()?size-1:Math.min(size-1,Long.parseLong(p[1]));}if(a>=size||a>b)throw new IllegalArgumentException();return new long[]{a,b};}
}
