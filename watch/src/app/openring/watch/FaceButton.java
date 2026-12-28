package app.openring.watch;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import androidx.wear.watchface.complications.data.ComplicationData;
import androidx.wear.watchface.complications.data.ComplicationType;
import androidx.wear.watchface.complications.data.MonochromaticImage;
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData;
import androidx.wear.watchface.complications.data.PlainComplicationText;
import androidx.wear.watchface.complications.data.ShortTextComplicationData;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService;
import androidx.wear.watchface.complications.datasource.ComplicationRequest;

/** The microphone on the watch face itself, on any face with room for a small extra. */
public class FaceButton extends ComplicationDataSourceService {
    @Override
    public void onComplicationRequest(ComplicationRequest r, ComplicationRequestListener l) {
        try {
            l.onComplicationData(data(r.getComplicationType()));
        } catch (android.os.RemoteException ignored) {
            // the watch face is gone, it asks again when it is back
        }
    }

    @Override
    public ComplicationData getPreviewData(ComplicationType type) {
        return data(type);
    }

    /** What a tap opens. The number tells the two buttons apart, or one would open what the other does. */
    PendingIntent tap() {
        return open(5, new Intent(this, Talk.class).setAction("face"));
    }

    int icon() {
        return R.drawable.ic_mic;
    }

    String says() {
        return "Tell Healthbase";
    }

    String word() {
        return "Tell";
    }

    final PendingIntent open(int number, Intent i) {
        return PendingIntent.getActivity(this, number, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private ComplicationData data(ComplicationType type) {
        MonochromaticImage icon = new MonochromaticImage.Builder(Icon.createWithResource(this, icon())).build();
        PlainComplicationText says = new PlainComplicationText.Builder(says()).build();
        if (type == ComplicationType.MONOCHROMATIC_IMAGE) return new MonochromaticImageComplicationData.Builder(icon, says).setTapAction(tap()).build();
        if (type == ComplicationType.SHORT_TEXT) return new ShortTextComplicationData.Builder(new PlainComplicationText.Builder(word()).build(), says).setMonochromaticImage(icon).setTapAction(tap()).build();
        return null;
    }
}
