package app.openring.ui;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import app.openring.R;

/** The microphone in the panel that comes down from the top of the screen: one tap from any app. */
public final class SpeakTile extends TileService {
    /** Opens the app listening. */
    static Intent open(Context c) {
        return new Intent(c, MainActivity.class).setAction("app.openring.SPEAK").putExtra("speak", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /** For a button on a notification. */
    public static android.app.Notification.Action action(Context c) {
        return new android.app.Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_mic), "Speak",
                PendingIntent.getActivity(c, 71, open(c), PendingIntent.FLAG_IMMUTABLE)).build();
    }

    @Override
    public void onStartListening() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(Tile.STATE_INACTIVE); // a button, not a switch
        t.updateTile();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onClick() {
        unlockAndRun(new Runnable() {
            @Override
            public void run() {
                if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(SpeakTile.this, 72, open(SpeakTile.this), PendingIntent.FLAG_IMMUTABLE));
                else startActivityAndCollapse(open(SpeakTile.this));
            }
        });
    }

    /** Android asks whether the tile may join the panel. From Android 13. */
    static void add(final Context c) {
        if (Build.VERSION.SDK_INT < 33) return;
        c.getSystemService(android.app.StatusBarManager.class).requestAddTileService(new ComponentName(c, SpeakTile.class), "Speak", Icon.createWithResource(c, R.drawable.ic_mic), c.getMainExecutor(),
                new java.util.function.Consumer<Integer>() {
                    @Override
                    public void accept(Integer r) {
                        if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) Snack.show(c, Snack.OK, "Added. Swipe down twice and tap Speak.");
                        else if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Snack.show(c, Snack.INFO, "Speak is already there. Swipe down twice.");
                    }
                });
    }
}
