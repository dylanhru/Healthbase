package app.openring.sync;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a restart or an update of the app the watch can connect again without opening the app first. */
public final class WatchBoot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        WatchService.start(c);
    }
}
