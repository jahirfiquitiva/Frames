package dev.jahir.frames.ui.viewholders

import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.View
import androidx.annotation.ColorInt
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import dev.jahir.frames.R
import dev.jahir.frames.extensions.context.boolean
import dev.jahir.frames.extensions.resources.asBitmap
import dev.jahir.frames.extensions.utils.bestTextColor
import dev.jahir.frames.extensions.views.context
import dev.jahir.harmonic.colors.HarmonicColorExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

abstract class PaletteGeneratorViewHolder(view: View) : RecyclerView.ViewHolder(view) {

    internal val shouldColorTiles: Boolean by lazy {
        context.boolean(R.bool.enable_colored_tiles)
    }

    // The picture this cell shows now, so colors computed for a previous one are not applied
    private var paletteKey: String? = null

    /**
     * Returns the callback for the image loaded for [key], usually its URL. The tile colors are
     * computed off the main thread and cached by [key], so scrolling back to a cell reuses them.
     */
    internal fun paletteGenerator(key: String): (drawable: Drawable?) -> Unit {
        paletteKey = key
        return { drawable ->
            onDrawableReady(drawable)
            if (shouldColorTiles) generatePalette(key, drawable)
        }
    }

    private fun generatePalette(key: String, drawable: Drawable?) {
        tileColorsCache.get(key)?.let {
            applyTileColors(key, it)
            return
        }
        val bitmap = drawable?.asBitmap() ?: return
        val scope = itemView.findViewTreeLifecycleOwner()?.lifecycleScope ?: return
        scope.launch {
            val tileColors = withContext(Dispatchers.Default) {
                val harmonic = HarmonicColorExtractor()
                    .setBitmap(bitmap)
                    .setBottomSide()
                    .getColors()
                TileColors(harmonic.backgroundColor, harmonic.bestTextColor)
            }
            tileColorsCache.put(key, tileColors)
            applyTileColors(key, tileColors)
        }
    }

    private fun applyTileColors(key: String, tileColors: TileColors) {
        if (key == paletteKey) doWithColors(tileColors.background, tileColors.text)
    }

    open fun onDrawableReady(drawable: Drawable?) {}
    abstract fun doWithColors(@ColorInt bgColor: Int, @ColorInt textColor: Int)

    private class TileColors(@ColorInt val background: Int, @ColorInt val text: Int)

    private companion object {
        val tileColorsCache = LruCache<String, TileColors>(500)
    }
}
