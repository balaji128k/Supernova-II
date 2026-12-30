package com.supernova.launcher.ui

import android.view.View
import com.supernova.launcher.R

// The home screen behind a folder that opens without a card
// (FolderTransition.BLOOM and ZOOM): it fades away as the folder's apps come
// out of their icon, leaving the bare wallpaper, and for ZOOM it is also drawn
// in toward the folder, about the icon, as it goes.
//
// apply(0) is the home screen as it was and apply(1) is gone. restore() puts
// it back for good, whichever way the folder went: closed, replaced by
// another, or its window lost. Only one backdrop is live at a time. One that
// takes over from another (a folder opened in place of a folder) starts from
// where that one had got to, so the home screen doesn't flash back between.
internal class FolderBackdrop private constructor(
    // Each view the folder hides, with the alpha it rests at.
    private val resting: Map<View, Float>,
    // What the home screen is scaled to by the end, and by how far along
    // it has faded out.
    private val scaleTo: Float,
    private val goneAt: Float,
    // How far gone the home screen already was when this one took over.
    private var floor: Float
) {
    private var live = true

    // How far gone the home screen was drawn last.
    private var drawn = floor

    // progress: how far the folder is open, 0 to 1.
    fun apply(progress: Float) {
        if (!live) return
        if (progress >= 1f) floor = 0f
        val p = maxOf(progress, floor).coerceIn(0f, 1f)
        drawn = p
        val alpha = 1f - (p / goneAt).coerceAtMost(1f)
        val scale = 1f + (scaleTo - 1f) * p
        for ((view, base) in resting) {
            view.alpha = base * alpha
            view.scaleX = scale
            view.scaleY = scale
        }
    }

    // The home screen as it was. Safe to call again, and from a backdrop
    // that another has taken over from, which then leaves it to that one.
    fun restore() {
        if (!live) return
        live = false
        if (current === this) current = null
        for ((view, base) in resting) {
            view.alpha = base
            view.scaleX = 1f
            view.scaleY = 1f
            view.resetPivot()
        }
    }

    companion object {
        private val HOME_VIEWS = listOf(
            R.id.workspacePager, R.id.dockBar, R.id.pageIndicator,
            R.id.dockSwipeIndicator, R.id.desktopSearchBar, R.id.desktopSearchWidget
        )

        private var current: FolderBackdrop? = null

        // The backdrop for a folder opened from `anchor`, or null where the
        // folder isn't on the home screen or the dock (the drawer's, a search
        // result's): those open as the classic card, over what is under them.
        fun of(anchor: View, zoom: Boolean, tuning: FolderTuning): FolderBackdrop? {
            val root = anchor.rootView
            val views = HOME_VIEWS.mapNotNull { root.findViewById<View>(it) }
            val pager = root.findViewById<View>(R.id.workspacePager)
            val dock = root.findViewById<View>(R.id.dockBar)
            if (!anchor.isInside(pager) && !anchor.isInside(dock)) return null

            // A live one on these same views is the folder this one replaces.
            val before = current?.takeIf { it.live && it.resting.keys == views.toSet() }
            if (before == null) current?.live = false
            val resting = before?.resting ?: views.associateWith { it.alpha }
            // ZOOM draws in about the folder's icon; BLOOM draws back about
            // the middle of the screen.
            if (before == null) pivotOn(if (zoom) anchor else null, root, views)
            before?.live = false
            val scaleTo = (if (zoom) tuning.zoomHomePct else tuning.bloomHomePct) / 100f
            return FolderBackdrop(resting, scaleTo, tuning.homeFadePct / 100f, floor = before?.drawn ?: 0f)
                .also { current = it }
        }

        // Every view scales about one point on the screen.
        private fun pivotOn(anchor: View?, root: View, views: List<View>) {
            val icon: View = anchor?.let { it.findViewById<View>(R.id.icon) ?: it.findViewById<View>(R.id.appIcon) ?: it } ?: root
            val iconAt = IntArray(2).also(icon::getLocationOnScreen)
            val x = iconAt[0] + icon.width / 2f
            val y = iconAt[1] + icon.height / 2f
            for (view in views) {
                val at = IntArray(2).also(view::getLocationOnScreen)
                view.pivotX = x - at[0]
                view.pivotY = y - at[1]
            }
        }

        private fun View.isInside(ancestor: View?): Boolean {
            if (ancestor == null) return false
            var view: View? = this
            while (view != null) {
                if (view === ancestor) return true
                view = view.parent as? View
            }
            return false
        }
    }
}
