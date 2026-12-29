package dev.voiceremote

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** A tile with one button that opens the app already listening. */
class SpeakTile : TileService() {

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> = Futures.immediateFuture(
        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout()))
            .build()
    )

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = Futures.immediateFuture(
        ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build()
    )

    private fun layout(): LayoutElementBuilders.LayoutElement {
        val column = LayoutElementBuilders.Column.Builder()
            .addContent(text(getString(R.string.app_name), 14f, 0xFFB8C4C2.toInt()))
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(12f)).build())
            .addContent(button())
            .build()
        // The Box centres its content by default.
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .addContent(column)
            .build()
    }

    private fun button(): LayoutElementBuilders.LayoutElement {
        val activity = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName)
            .setClassName(MainActivity::class.java.name)
            .addKeyToExtraMapping(MainActivity.EXTRA_SPEAK, ActionBuilders.booleanExtra(true))
            .build()
        val modifiers = ModifiersBuilders.Modifiers.Builder()
            .setClickable(
                ModifiersBuilders.Clickable.Builder()
                    .setId("speak")
                    .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build())
                    .build()
            )
            .setBackground(
                ModifiersBuilders.Background.Builder()
                    .setColor(argb(0xFF9DB4FF.toInt()))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(32f)).build())
                    .build()
            )
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(140f))
            .setHeight(dp(64f))
            .setModifiers(modifiers)
            .addContent(text(getString(R.string.tile_button), 20f, 0xFF10183A.toInt()))
            .build()
    }

    private fun text(value: String, size: Float, color: Int) =
        LayoutElementBuilders.Text.Builder()
            .setText(value)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).build()
            )
            .build()

    private companion object {
        const val RESOURCES = "1"
    }
}
