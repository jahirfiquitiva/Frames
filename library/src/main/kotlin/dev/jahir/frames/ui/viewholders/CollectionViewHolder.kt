package dev.jahir.frames.ui.viewholders

import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import coil3.dispose
import dev.jahir.frames.R
import dev.jahir.frames.data.models.Collection
import dev.jahir.frames.extensions.context.boolean
import dev.jahir.frames.extensions.context.string
import dev.jahir.frames.extensions.resources.withAlpha
import dev.jahir.frames.extensions.views.context
import dev.jahir.frames.extensions.views.findView
import dev.jahir.frames.extensions.views.loadFramesPicResPlaceholder

class CollectionViewHolder(view: View) : PaletteGeneratorViewHolder(view) {

    private val image: AppCompatImageView? by view.findView(R.id.wallpaper_image)
    private val title: TextView? by view.findView(R.id.collection_title)
    private val count: TextView? by view.findView(R.id.collection_count)
    private val detailsBackground: View? by view.findView(R.id.collection_details_background)
    private val defaultDetailsBackground: Drawable? = detailsBackground?.background
    private val defaultTitleColors: ColorStateList? = title?.textColors
    private val defaultCountColors: ColorStateList? = count?.textColors
    private var tileColorsApplied: Boolean = false

    fun bind(
        collection: Collection,
        onClick: ((collection: Collection) -> Unit)? = null
    ) {
        if (tileColorsApplied) resetTileColors()
        title?.text = collection.displayName
        count?.text = collection.count.toString()
        itemView.setOnClickListener { onClick?.invoke(collection) }
        collection.cover?.let {
            image?.loadFramesPicResPlaceholder(
                it.url,
                it.thumbnail,
                context.string(R.string.collections_placeholder),
                onImageLoaded = paletteGenerator(it.url)
            )
        } ?: run {
            // A reused cell would otherwise keep the previous collection's picture
            image?.dispose()
            image?.setImageDrawable(null)
        }
    }

    private fun resetTileColors() {
        detailsBackground?.background = defaultDetailsBackground
        title?.setTextColor(defaultTitleColors)
        count?.setTextColor(defaultCountColors)
        tileColorsApplied = false
    }

    override fun doWithColors(bgColor: Int, textColor: Int) {
        detailsBackground?.setBackgroundColor(
            bgColor.withAlpha(
                if (context.boolean(R.bool.enable_filled_collection_preview))
                    FILLED_COLORED_TILES_ALPHA
                else WallpaperViewHolder.COLORED_TILES_ALPHA
            )
        )
        title?.setTextColor(textColor)
        count?.setTextColor(textColor)
        tileColorsApplied = true
    }

    companion object {
        private const val FILLED_COLORED_TILES_ALPHA =
            WallpaperViewHolder.COLORED_TILES_ALPHA - .15F
    }
}
