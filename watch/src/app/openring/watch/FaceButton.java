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
import androidx.wear.watchface.complications.data.SmallImage;
import androidx.wear.watchface.complications.data.SmallImageComplicationData;
import androidx.wear.watchface.complications.data.SmallImageType;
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

    /** The picture in its own colours, for faces that show one; 0 when there is only the icon in one colour. */
    int logo() {
        return 0;
    }

    final PendingIntent open(int number, Intent i) {
        return PendingIntent.getActivity(this, number, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private ComplicationData data(ComplicationType type) {
        MonochromaticImage icon = new MonochromaticImage.Builder(Icon.createWithResource(this, icon())).build();
        PlainComplicationText says = new PlainComplicationText.Builder(says()).build();
        if (type == ComplicationType.MONOCHROMATIC_IMAGE) return new MonochromaticImageComplicationData.Builder(icon, says).setTapAction(tap()).build();
        SmallImage logo = logo() == 0 ? null : new SmallImage.Builder(Icon.createWithResource(this, logo()), SmallImageType.ICON).build();
        if (type == ComplicationType.SMALL_IMAGE && logo != null) return new SmallImageComplicationData.Builder(logo, says).setTapAction(tap()).build();
        if (type == ComplicationType.SHORT_TEXT) {
            ShortTextComplicationData.Builder b = new ShortTextComplicationData.Builder(new PlainComplicationText.Builder(word()).build(), says).setMonochromaticImage(icon).setTapAction(tap());
            return (logo == null ? b : b.setSmallImage(logo)).build();
        }
        return null;
    }
}
