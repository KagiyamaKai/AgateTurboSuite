package com.kagiyama.gameTurbo;

import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

public class ClearRamTileService extends TileService {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean cleaning = false;

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(cleaning ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Turbo Boost");
        if (Build.VERSION.SDK_INT >= 29 && !cleaning) t.setSubtitle("Smart RAM clean");
        t.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (cleaning) return;
        cleaning = true;
        Tile t = getQsTile();
        if (t != null) {
            t.setState(Tile.STATE_ACTIVE);
            t.setLabel("Boosting…");
            t.updateTile();
        }
        RootShell.EXEC.execute(() -> {
            GuardEngine.CleanResult res = GuardEngine.cleanUnnecessaryRam(ClearRamTileService.this, "");
            ui.post(() -> {
                cleaning = false;
                Tile tile = getQsTile();
                if (tile != null) {
                    tile.setState(Tile.STATE_INACTIVE);
                    tile.setLabel("Turbo Boost");
                    if (Build.VERSION.SDK_INT >= 29) {
                        tile.setSubtitle(res.rootOk ? ("Freed " + res.freedMb + " MB") : "Grant root");
                    }
                    tile.updateTile();
                }
                if (!res.rootOk) {
                    Toast.makeText(getApplicationContext(), "Agate Turbo: grant root in KernelSU-Next", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(getApplicationContext(),
                            "Stopped " + res.stoppedCount + " apps · freed " + res.freedMb + " MB",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }
}
