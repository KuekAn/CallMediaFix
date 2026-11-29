package com.kuek.callmediafix;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

abstract class PrefTile extends TileService {
    private final String key;

    PrefTile(String key) {
        this.key = key;
    }

    private void render() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean on = Prefs.get(this, key);
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setSubtitle(KeyService.instance == null ? "Service off" : on ? "On" : "Off");
        t.updateTile();
    }

    @Override public void onStartListening() { render(); }

    @Override public void onClick() {
        Prefs.toggle(this, key);
        render();
    }
}
