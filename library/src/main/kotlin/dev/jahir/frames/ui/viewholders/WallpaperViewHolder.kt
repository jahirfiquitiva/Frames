package dev.jahir.frames.ui.viewholders

import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView
import androidx.core.view.postDelayed
import androidx.core.widget.CompoundButtonCompat
import com.google.android.material.card.MaterialCardView
import dev.jahir.frames.R
import dev.jahir.frames.data.models.Wallpaper
import dev.jahir.frames.extensions.context.string
import dev.jahir.frames.extensions.resources.dpToPx
import dev.jahir.frames.extensions.resources.hasContent
import dev.jahir.frames.extensions.resources.withAlpha
import dev.jahir.frames.extensions.views.context
import dev.jahir.frames.extensions.views.findView
import dev.jahir.frames.extensions.views.gone
import dev.jahir.frames.extensions.views.loadFramesPicResPlaceholder
import dev.jahir.frames.extensions.views.setPaddingTop
import dev.jahir.frames.extensions.views.visible
import dev.jahir.frames.extensions.views.visibleIf
import dev.jahir.frames.ui.activities.ViewerActivity
import dev.jahir.frames.ui.widgets.FavoriteCheckbox
import dev.jahir.frames.ui.widgets.PortraitImageView

class WallpaperViewHolder(view: View) : PaletteGeneratorViewHolder(view) {
    internal val card: MaterialCardView? by view.findView(R.id.card)
    internal val image: PortraitImageView? by view.findView(R.id.wallpaper_image)
    internal val title: TextView? by view.findView(R.id.wallpaper_name)
    internal val author: TextView? by view.findView(R.id.wallpaper_author)
    internal val favorite: FavoriteCheckbox? by view.findView(R.id.fav_button)
    private val detailsBackground: View? by view.findView(R.id.wallpaper_details_background)

    private val defaultTitleColors: ColorStateList? = title?.textColors
    private val defaultAuthorColors: ColorStateList? = author?.textColors
    private var tileColorsApplied: Boolean = false

    fun bind(
        wallpaper: Wallpaper,
        canShowFavoritesButton: Boolean,
        canModifyFavorites: Boolean,
        onClick: (Wallpaper, WallpaperViewHolder) -> Unit,
        onFavClick: (Boolean, Wallpaper) -> Unit
    ) {
        if (tileColorsApplied) resetTileColors()
        favorite?.isChecked = wallpaper.isInFavorites
        // A reused cell shows the heart of its new wallpaper without playing the animation
        favorite?.jumpDrawablesToCurrentState()
        bindFavorite(wallpaper, canShowFavoritesButton, canModifyFavorites, onClick, onFavClick)

        card?.transitionName = ViewerActivity.TRANSITION_NAME
        title?.text = wallpaper.name
        author?.text = wallpaper.author
        author?.visibleIf(wallpaper.author.hasContent())
        image?.loadFramesPicResPlaceholder(
            wallpaper.url,
            wallpaper.thumbnail,
            context.string(R.string.wallpapers_placeholder),
            onImageLoaded = paletteGenerator(wallpaper.url)
        )
    }

    /**
     * Updates only the heart and the listeners, so the image is not loaded again. When the heart
     * already shows the new state, because the user tapped it, its animation keeps playing.
     */
    fun bindFavorite(
        wallpaper: Wallpaper,
        canShowFavoritesButton: Boolean,
        canModifyFavorites: Boolean,
        onClick: (Wallpaper, WallpaperViewHolder) -> Unit,
        onFavClick: (Boolean, Wallpaper) -> Unit
    ) {
        itemView.setOnClickListener { onClick(wallpaper, this) }
        if (canShowFavoritesButton) {
            if (favorite?.isChecked != wallpaper.isInFavorites)
                favorite?.isChecked = wallpaper.isInFavorites
            favorite?.canCheck = canModifyFavorites
            favorite?.setOnClickListener { view ->
                // Read now: by the time the delay ends, the cell may show another wallpaper
                val checked = (view as? FavoriteCheckbox)?.isChecked ?: wallpaper.isInFavorites
                view.postDelayed(FAV_DELAY) { onFavClick(checked, wallpaper) }
            }
            favorite?.onDisabledClickListener = { onFavClick(wallpaper.isInFavorites, wallpaper) }
            favorite?.visible()
        } else favorite?.gone()
    }

    private fun resetTileColors() {
        image?.resetColors()
        title?.setTextColor(defaultTitleColors)
        author?.setTextColor(defaultAuthorColors)
        favorite?.let { CompoundButtonCompat.setButtonTintList(it, null) }
        tileColorsApplied = false
    }

    @Suppress("ConstantConditionIf")
    override fun doWithColors(bgColor: Int, textColor: Int) {
        if (GRADIENT_CENTER_ALPHA <= .5F) {
            detailsBackground?.post {
                detailsBackground?.setPaddingTop(96.dpToPx)
                image?.postDelayed(2) { updateImageColors(bgColor) }
            }
        } else updateImageColors(bgColor)
        title?.setTextColor(textColor)
        author?.setTextColor(textColor)
        favorite?.let {
            CompoundButtonCompat.setButtonTintList(it, ColorStateList.valueOf(textColor))
        }
        tileColorsApplied = true
    }

    private fun updateImageColors(bgColor: Int) {
        image?.setOverlayColor(bgColor.withAlpha(OVERLAY_ALPHA))
        image?.setGradientColors(
            intArrayOf(
                bgColor.withAlpha(GRADIENT_END_ALPHA),
                bgColor.withAlpha(GRADIENT_CENTER_ALPHA),
                bgColor.withAlpha(GRADIENT_START_ALPHA)
            )
        )
    }

    companion object {
        private const val FAV_DELAY = 100L
        internal const val COLORED_TILES_ALPHA = .9F
        private const val GRADIENT_START_ALPHA = .9F
        private const val GRADIENT_CENTER_ALPHA = .9F
        private const val GRADIENT_END_ALPHA = .9F
        private const val OVERLAY_ALPHA = .15F
    }
}
