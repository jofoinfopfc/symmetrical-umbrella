package com.odrtsp.admin;
import java.net.*; import java.util.*;
final class Config {
 int version=1,chunkMB=10,minKeep=2,keepCount=144; long spoolMB=4096,maxTotalMB=900; int keepHours=24; String rotation="SIZE_AGE",windows="",clientId=BuildConfig.CLIENT_ID; boolean allowPublic=false,chargingOnly=false; Cam[] cameras=new Cam[4];
 Config(){for(int i=0;i<cameras.length;i++)cameras[i]=new Cam();}
 static class Cam {String rtspUrl="",streamKind="SUB_ONLY"; boolean enabled,allowOverCap,useHostname,enableAudio=true; int maxBitrateKbps=512;}
 static final int MAX_CAMERAS=8;
 static final class Invalid extends IllegalArgumentException {
  Invalid(String message){super(message);}
 }
 void validate(Config old){
  if(spoolMB<0||spoolMB>100000000||version!=1||cameras==null||cameras.length<1||cameras.length>MAX_CAMERAS||chunkMB<1||chunkMB>20||minKeep<1||keepCount<minKeep||keepHours<1||maxTotalMB<1||maxTotalMB>100000000||!Arrays.asList("SIZE_AGE","SIZE","COUNT","AGE","COUNT_AND_AGE").contains(rotation)||clientId==null||(!clientId.isEmpty()&&!clientId.matches("[0-9A-Fa-f-]{36}")))throw new Invalid("Invalid general settings. Check the retention, capacity, and OneDrive settings.");
  try{Window.open(windows,0);}catch(IllegalArgumentException ex){throw new Invalid("Invalid upload window. Use HH:mm-HH:mm or leave it empty.");}
  Set<String> urls=new HashSet<>();
  for(int i=0;i<cameras.length;i++){
   Cam c=cameras[i];String slot="Camera "+(i+1)+": ";
   if(c==null||c.rtspUrl==null||!"SUB_ONLY".equals(c.streamKind)||c.maxBitrateKbps<64||c.maxBitrateKbps>512)throw new Invalid(slot+"use SUB_ONLY and a bitrate cap of 64–512 kbps.");
   if(c.rtspUrl.isEmpty()&&old!=null&&i<old.cameras.length)c.rtspUrl=old.cameras[i].rtspUrl;
   if(c.rtspUrl.isEmpty()){
    if(c.enabled)throw new Invalid(slot+"enter the RTSP sub-stream URL before enabling this slot.");
    continue;
   }
   try{
    URI u=new URI(c.rtspUrl);
    if(!"rtsp".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getFragment()!=null||c.rtspUrl.matches("(?s).*[\\s\\p{Cntrl}].*")||u.getPort()==0||u.getPort()>65535)throw new URISyntaxException("", "invalid RTSP endpoint");
   }catch(URISyntaxException ex){throw new Invalid(slot+"enter a valid rtsp:// sub-stream URL. Percent-encode special characters in credentials.");}
   if(c.enabled&&!urls.add(c.rtspUrl))throw new Invalid(slot+"this URL is already used by another enabled camera.");
  }
 }
 static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid configuration");}
 static String resolved(Cam c)throws Exception{URI u=new URI(c.rtspUrl);if(c.useHostname)return "rtsp"+c.rtspUrl.substring(4);String host=InetAddress.getByName(u.getHost()).getHostAddress();if(host.contains(":"))host="["+host+"]";return "rtsp://"+(u.getRawUserInfo()==null?"":u.getRawUserInfo()+"@")+host+(u.getPort()<0?"":":"+u.getPort())+u.getRawPath()+(u.getRawQuery()==null?"":"?"+u.getRawQuery());}
}
