package app.openring.watch;

import androidx.concurrent.futures.ResolvableFuture;
import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ColorBuilders;
import androidx.wear.protolayout.DimensionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.TileService;
import com.google.common.util.concurrent.ListenableFuture;

/** The tile, one swipe from the watch face: the microphone, and next to it food and feedback. */
public final class QuickTile extends TileService {
    private static final String VERSION = "1";

    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(RequestBuilders.TileRequest r) {
        ResolvableFuture<TileBuilders.Tile> f = ResolvableFuture.create();
        f.set(new TileBuilders.Tile.Builder().setResourcesVersion(VERSION).setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(getPackageName()))).build());
        return f;
    }

    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(RequestBuilders.ResourcesRequest r) {
        ResolvableFuture<ResourceBuilders.Resources> f = ResolvableFuture.create();
        f.set(new ResourceBuilders.Resources.Builder().setVersion(VERSION).addIdToImageMapping("mic", image(R.drawable.ic_mic)).addIdToImageMapping("food", image(R.drawable.ic_food)).addIdToImageMapping("feedback", image(R.drawable.ic_feedback)).build());
        return f;
    }

    private static ResourceBuilders.ImageResource image(int id) {
        return new ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(new ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(id).build()).build();
    }

    static LayoutElementBuilders.LayoutElement layout(String app) {
        LayoutElementBuilders.Row two = new LayoutElementBuilders.Row.Builder().addContent(button(app, "food", "Say what you had", 52, Look.FOOD, Look.CARD))
                .addContent(new LayoutElementBuilders.Spacer.Builder().setWidth(DimensionBuilders.dp(10)).build()).addContent(button(app, "feedback", "Feedback on the app", 52, Look.BLUE, Look.CARD)).build();
        return new LayoutElementBuilders.Box.Builder().setWidth(DimensionBuilders.expand()).setHeight(DimensionBuilders.expand()).addContent(
                new LayoutElementBuilders.Column.Builder().addContent(button(app, "mic", "Tell Healthbase", 84, Look.INK, Look.MINT)).addContent(new LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(8)).build()).addContent(two).build()).build();
    }

    private static LayoutElementBuilders.LayoutElement button(String app, String id, String says, int size, int color, int back) {
        ActionBuilders.AndroidActivity a = new ActionBuilders.AndroidActivity.Builder().setPackageName(app).setClassName(app + ".Talk").addKeyToExtraMapping("kind", ActionBuilders.stringExtra(id.equals("mic") ? "tell" : id)).build();
        ModifiersBuilders.Modifiers m = new ModifiersBuilders.Modifiers.Builder()
                .setClickable(new ModifiersBuilders.Clickable.Builder().setId(id).setOnClick(new ActionBuilders.LaunchAction.Builder().setAndroidActivity(a).build()).build())
                .setSemantics(new ModifiersBuilders.Semantics.Builder().setContentDescription(says).build())
                .setBackground(new ModifiersBuilders.Background.Builder().setColor(ColorBuilders.argb(back)).setCorner(new ModifiersBuilders.Corner.Builder().setRadius(DimensionBuilders.dp(size / 2f)).build()).build()).build();
        return new LayoutElementBuilders.Box.Builder().setWidth(DimensionBuilders.dp(size)).setHeight(DimensionBuilders.dp(size)).setModifiers(m).addContent(
                new LayoutElementBuilders.Image.Builder().setResourceId(id).setWidth(DimensionBuilders.dp(size * .5f)).setHeight(DimensionBuilders.dp(size * .5f))
                        .setColorFilter(new LayoutElementBuilders.ColorFilter.Builder().setTint(ColorBuilders.argb(color)).build()).build()).build();
    }
}
