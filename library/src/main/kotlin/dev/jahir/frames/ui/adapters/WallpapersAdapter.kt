package dev.jahir.frames.ui.adapters

import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import dev.jahir.frames.R
import dev.jahir.frames.data.models.Wallpaper
import dev.jahir.frames.extensions.views.inflate
import dev.jahir.frames.ui.viewholders.WallpaperViewHolder

internal class WallpapersAdapter(
    private val canShowFavoritesButton: Boolean = true,
    canModifyFavorites: Boolean = true,
    var onClick: (Wallpaper, WallpaperViewHolder) -> Unit = { _, _ -> },
    var onFavClick: (Boolean, Wallpaper) -> Unit = { _, _ -> }
) : ListAdapter<Wallpaper, WallpaperViewHolder>(WallpapersDiffCallback) {

    var canModifyFavorites: Boolean = canModifyFavorites
        set(value) {
            if (field == value) return
            field = value
            notifyItemRangeChanged(0, itemCount, FAVORITE_PAYLOAD)
        }

    var wallpapers: List<Wallpaper>
        get() = currentList
        // A copy, because callers pass lists they change later, and the diff needs the old one
        set(value) = submitList(value.toList())

    override fun onBindViewHolder(holder: WallpaperViewHolder, position: Int) {
        holder.bind(
            getItem(position),
            canShowFavoritesButton,
            canModifyFavorites,
            onClick,
            onFavClick
        )
    }

    override fun onBindViewHolder(
        holder: WallpaperViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == FAVORITE_PAYLOAD }) {
            holder.bindFavorite(
                getItem(position),
                canShowFavoritesButton,
                canModifyFavorites,
                onClick,
                onFavClick
            )
        } else super.onBindViewHolder(holder, position, payloads)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WallpaperViewHolder =
        WallpaperViewHolder(parent.inflate(R.layout.item_wallpaper))

    private object WallpapersDiffCallback : DiffUtil.ItemCallback<Wallpaper>() {
        override fun areItemsTheSame(oldItem: Wallpaper, newItem: Wallpaper): Boolean =
            oldItem.url == newItem.url

        // isInFavorites is declared outside the constructor, so equals does not compare it
        override fun areContentsTheSame(oldItem: Wallpaper, newItem: Wallpaper): Boolean =
            oldItem == newItem && oldItem.isInFavorites == newItem.isInFavorites

        override fun getChangePayload(oldItem: Wallpaper, newItem: Wallpaper): Any? =
            if (oldItem == newItem) FAVORITE_PAYLOAD else null
    }

    private companion object {
        // Only the heart changed, so the image is not loaded again
        const val FAVORITE_PAYLOAD = "favorite"
    }
}
