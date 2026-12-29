package app.openring.watch;

import android.app.PendingIntent;
import android.content.Intent;

/** The second button for the watch face: it opens Healthbase itself, where FaceButton listens at once. */
public final class FaceOpen extends FaceButton {
    @Override
    PendingIntent tap() {
        return open(6, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, Main.class));
    }

    @Override
    int icon() {
        return R.drawable.ic_healthbase;
    }

    @Override
    int logo() {
        return R.drawable.ic_logo;
    }

    @Override
    String says() {
        return "Open Healthbase";
    }

    @Override
    String word() {
        return "Open";
    }
}
