package com.tzmod;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** Quick Settings tile: turns the time zone override on/off (needs root, like the app). */
public class ToggleTile extends TileService {

    @Override
    public void onStartListening() {
        paint();
    }

    @Override
    public void onClick() {
        Cfg c = Cfg.read(getContentResolver());
        if (c.tz.isEmpty()) {
            Toast.makeText(this, "Open TZ Mod and choose a time zone first", Toast.LENGTH_LONG).show();
            return;
        }
        final String v = c.on ? "0" : "1";
        Tile t = getQsTile();
        if (t != null) {
            t.setState(c.on ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
            t.updateTile();
        }
        new Thread(() -> {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                        "settings put global " + Cfg.K_ON + " " + v});
                p.waitFor();
            } catch (Exception ignored) {}
        }).start();
    }

    void paint() {
        Tile t = getQsTile();
        if (t == null) return;
        Cfg c = Cfg.read(getContentResolver());
        t.setLabel("TZ Mod");
        t.setState(c.on && !c.tz.isEmpty() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
