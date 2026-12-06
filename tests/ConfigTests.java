package com.odrtsp.admin;

// Standalone tests: stub only the generated BuildConfig constant used by Config.
public final class ConfigTests {
    static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    static void rejects(Config cfg, Config old, String message) {
        try {
            cfg.validate(old);
            throw new AssertionError("Invalid configuration passed");
        } catch (Config.Invalid ex) {
            require(ex.getMessage().contains(message));
            require(!ex.getMessage().contains("sensitive"));
        }
    }
    public static void main(String[] args) {
        Config cfg=new Config();
        cfg.validate(null);
        cfg.cameras[0].enabled=true;
        rejects(cfg,null,"Camera 1: enter the RTSP");
        cfg.cameras[0].rtspUrl="rtsp://u:sensitive@camera.local/bad path";
        rejects(cfg,null,"valid rtsp://");
        String url="rtsp://u:sensitive%40%21@camera.local:554/sub?stream=2";
        cfg.cameras[0].rtspUrl=url;
        cfg.validate(null);
        Config update=new Config();
        update.cameras[0].enabled=false;
        update.validate(cfg);
        require(update.cameras[0].rtspUrl.equals(url));
        update.cameras[0].enabled=true;
        update.cameras[1].enabled=true;
        update.cameras[1].rtspUrl=url;
        rejects(update,cfg,"Camera 2: this URL is already used");
        System.out.println("Config validation tests passed");
    }
}
