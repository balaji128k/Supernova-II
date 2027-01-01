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
    // Each view the folder covers, with the alpha it rests at.
    private val resting: Map<View, Float>,
    // What the home screen is scaled to by the end, and by how far along
    // it has faded out (BLOOM).
    private val scaleTo: Float,
    private val goneAt: Float,
    // How far gone the home screen already was when this one took over.
    private var floor: Float,
    // ZOOM: the home screen goes over to the surrounding-items look as it
    // zooms.
    private val solid: Boolean,
    private val surround: Int,
    // ZOOM: the opened folder's own icon, fading out as the folder opens.
    private val opened: View?,
    // Where each view's translation rests.
    private val restingAt: Map<View, Pair<Float, Float>>,
    // ZOOM: how far the folder's icon has to travel to reach the middle of
    // the screen. Scaling about the icon alone leaves it where it was.
    private val shiftX: Float,
    private val shiftY: Float
) {
    private var live = true
    private val openedAlpha = opened?.alpha ?: 1f

    // Darkens what is behind the open folder, where that look is picked.
    var scrim: View? = null

    // How far gone the home screen was drawn last.
    private var drawn = floor

    // progress: how far the folder is open, 0 to 1.
    fun apply(progress: Float) {
        if (!live) return
        if (progress >= 1f) floor = 0f
        val p = maxOf(progress, floor).coerceIn(0f, 1f)
        drawn = p
        // How far along the fade is, the same way for every look.
        val faded = (p / goneAt).coerceAtMost(1f)
        // What the home screen ends at: ZOOM goes to the picked look.
        val endAlpha = when {
            !solid -> 0f
            surround == FolderTuning.SURROUND_FADE_OUT -> 0f
            surround == FolderTuning.SURROUND_FADED -> FADED_ALPHA
            else -> 1f
        }
        val alpha = 1f + (endAlpha - 1f) * faded
        val scale = 1f + (scaleTo - 1f) * p
        for ((view, base) in resting) {
            view.alpha = base * alpha
            view.scaleX = scale
            view.scaleY = scale
            if (solid) {
                val (x, y) = restingAt.getValue(view)
                view.translationX = x + shiftX * p
                view.translationY = y + shiftY * p
            }
        }
        if (solid) {
            opened?.alpha = openedAlpha * (1f - (p / ICON_GONE_AT).coerceAtMost(1f))
            val dark = if (surround == FolderTuning.SURROUND_DARKENED) (DARKEN_ALPHA * faded).toInt() else 0
            scrim?.setBackgroundColor(dark shl 24)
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
            if (solid) {
                val (x, y) = restingAt.getValue(view)
                view.translationX = x
                view.translationY = y
            }
            view.resetPivot()
        }
        opened?.alpha = openedAlpha
        scrim?.setBackgroundColor(0)
    }

    companion object {
        // How far into the opening the pressed folder has faded out.
        private const val ICON_GONE_AT = 0.5f
        private const val FADED_ALPHA = 0.3f
        private const val DARKEN_ALPHA = 0xB0

        private val HOME_VIEWS = listOf(
            R.id.workspacePager, R.id.dockBar, R.id.pageIndicator,
            R.id.dockSwipeIndicator, R.id.desktopSearchBar, R.id.desktopSearchWidget
        )

        private var current: FolderBackdrop? = null

        // The home screen back while the folder stays up, unseen: an app is
        // being dragged out of it.
        fun release() {
            current?.restore()
        }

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
            if (before == null) current?.restore()
            val resting = before?.resting ?: views.associateWith { it.alpha }
            // ZOOM draws in about the folder's icon; BLOOM draws back about
            // the middle of the screen.
            val restingAt = before?.restingAt
                ?: views.associateWith { it.translationX to it.translationY }
            // One that takes over keeps the pivot, and so the travel, it had.
            var shiftX = before?.shiftX ?: 0f
            var shiftY = before?.shiftY ?: 0f
            if (before == null) {
                val (x, y) = pivotOn(if (zoom) anchor else null, root, views)
                if (zoom) {
                    val rootAt = IntArray(2).also(root::getLocationOnScreen)
                    shiftX = rootAt[0] + root.width / 2f - x
                    shiftY = rootAt[1] + root.height / 2f - y
                }
            }
            // The one replaced gives its hidden icon back before this one
            // takes its own note of it.
            before?.opened?.alpha = before?.openedAlpha ?: 1f
            before?.live = false
            val scaleTo = (if (zoom) tuning.zoomHomePct else tuning.bloomHomePct) / 100f
            val opened = anchor.takeIf { zoom && it !== pager }
            return FolderBackdrop(
                resting, scaleTo, (if (zoom) tuning.zoomFadePct else tuning.homeFadePct) / 100f, before?.drawn ?: 0f,
                zoom, tuning.surround, opened, restingAt, shiftX, shiftY
            ).also { current = it }
        }

        // Every view scales about one point on the screen.
        private fun pivotOn(anchor: View?, root: View, views: List<View>): Pair<Float, Float> {
            val icon: View = anchor?.let { it.findViewById<View>(R.id.icon) ?: it.findViewById<View>(R.id.appIcon) ?: it } ?: root
            val iconAt = IntArray(2).also(icon::getLocationOnScreen)
            val x = iconAt[0] + icon.width / 2f
            val y = iconAt[1] + icon.height / 2f
            for (view in views) {
                val at = IntArray(2).also(view::getLocationOnScreen)
                view.pivotX = x - at[0]
                view.pivotY = y - at[1]
            }
            return x to y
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
