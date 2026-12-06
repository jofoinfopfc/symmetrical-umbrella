package com.odrtsp.admin;
import com.google.gson.JsonObject;
import java.io.*;
final class Metrics {
    private final Engine engine;
    private String previous=""; private long last;
    Metrics(Engine e){engine=e;}
    void load(){try{String raw=engine.b.read("metrics-v1");if(raw==null)return;JsonObject o=Cloud.obj(raw);long day=o.get("utcDay").getAsLong();engine.extraLost=o.get("droppedSeconds").getAsLong();engine.flashDay=System.currentTimeMillis()/86400000L;if(day==engine.flashDay)engine.flash=o.get("flashBytes").getAsLong();previous=raw;}catch(Exception ex){engine.b.log("Metrics unavailable; counters restarted");}}
    synchronized void checkpoint(){long now=Media.now();if(now-last<60000)return;last=now;long loss=engine.lostSeconds();JsonObject o=new JsonObject();o.addProperty("utcDay",engine.flashDay);o.addProperty("flashBytes",engine.flash);o.addProperty("droppedSeconds",loss);String raw=o.toString();if(raw.equals(previous))return;try{engine.b.write("metrics-v1",raw);previous=raw;}catch(IOException ex){engine.b.log("Metrics write failed");}}
}
