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
public final class FaceButton extends ComplicationDataSourceService {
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

    private ComplicationData data(ComplicationType type) {
        PendingIntent open = PendingIntent.getActivity(this, 5, new Intent(this, Talk.class).setAction("face").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        MonochromaticImage mic = new MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_mic)).build();
        PlainComplicationText says = new PlainComplicationText.Builder("Tell Healthbase").build();
        if (type == ComplicationType.MONOCHROMATIC_IMAGE) return new MonochromaticImageComplicationData.Builder(mic, says).setTapAction(open).build();
        if (type == ComplicationType.SHORT_TEXT) return new ShortTextComplicationData.Builder(new PlainComplicationText.Builder("Tell").build(), says).setMonochromaticImage(mic).setTapAction(open).build();
        return null;
    }
}
