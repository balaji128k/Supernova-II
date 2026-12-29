package com.supernova.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import com.supernova.launcher.R

// A folder with no card, coming out of its icon and going back into it
// (FolderTransition.BLOOM and ZOOM).
//
// The folder's apps start as a small copy of themselves over the icon and
// grow, with a move to where they rest, while the home screen behind fades
// away (FolderBackdrop). The name comes in late, once the apps have mostly
// arrived. Closing is the same run backwards, and a little quicker.
//
// card: laid out, and where it rests. grid and title: the parts of it that
// fade in at their own time.
internal class FolderBloom(
    private val card: ViewGroup,
    anchor: View,
    private val grid: View,
    private val title: View,
    private val backdrop: FolderBackdrop
) : FolderMotion {

    private val restX = card.translationX
    private var restY = card.translationY

    // The icon's centre, in the card's parent.
    private val iconX: Float
    private val iconY: Float

    // 0 in the icon, 1 the open folder.
    private var progress = 0f
    private var running: ValueAnimator? = null

    override val isRunning: Boolean get() = running != null

    override var onFrame: (() -> Unit)? = null

    init {
        // The icon alone, not its label or the rest of its cell, as
        // FolderReveal takes it. A folder opened from somewhere else comes
        // out of the middle of whatever it was opened from.
        val icon: View? = anchor.findViewById(R.id.icon) ?: anchor.findViewById(R.id.appIcon)
        val from = icon ?: anchor
        val at = IntArray(2).also(from::getLocationOnScreen)
        val parentAt = IntArray(2).also((card.parent as View)::getLocationOnScreen)
        iconX = at[0] + from.width * from.scaleX / 2f - parentAt[0]
        iconY = at[1] + from.height * from.scaleY / 2f - parentAt[1]
    }

    // In the icon, for the frames before open().
    override fun prepare() = apply(0f)

    override fun open(durationMs: Long, onOpen: () -> Unit) {
        run(1f, durationMs, OPEN, onOpen).start()
    }

    // Back into the icon, from wherever the folder is: still opening, or
    // lifted clear of the keyboard. Not started. The home screen is back as
    // it was by the time this ends.
    override fun close(durationMs: Long): Animator {
        running?.cancel()
        // Only an open folder is ever lifted.
        if (progress >= 1f) restY = card.translationY
        return run(0f, durationMs, CLOSE) { backdrop.restore() }
    }

    private fun run(to: Float, durationMs: Long, curve: TimeInterpolator, onEnd: () -> Unit): ValueAnimator =
        ValueAnimator.ofFloat(progress, to).apply {
            duration = durationMs
            interpolator = curve
            addUpdateListener { apply(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (running === animation) running = null
                    if (!cancelled) onEnd()
                }
            })
            running = this
        }

    private fun apply(value: Float) {
        progress = value
        val scale = mix(START_SCALE, 1f, value)
        card.pivotX = card.width / 2f
        card.pivotY = card.height / 2f
        card.scaleX = scale
        card.scaleY = scale
        // From where the card rests at its size now: it resizes as apps are
        // taken out of it.
        card.translationX = mix(iconX - card.left - card.width / 2f, restX, value)
        card.translationY = mix(iconY - card.top - card.height / 2f, restY, value)
        grid.alpha = ramp(value, GRID_FROM, GRID_TO)
        title.alpha = ramp(value, TITLE_FROM, TITLE_TO)
        backdrop.apply(value)
        onFrame?.invoke()
    }

    companion object {
        // The reference's folder is up in about a third of a second, the
        // home screen already gone; it goes back in a little under that.
        const val OPEN_MS = 300L
        const val CLOSE_MS = 220L

        // The apps' size in the icon, against their size open.
        private const val START_SCALE = 0.3f

        // The parts of the way over which the apps, and then the name, come
        // in or go out.
        private const val GRID_FROM = 0f
        private const val GRID_TO = 0.2f
        private const val TITLE_FROM = 0.7f
        private const val TITLE_TO = 0.98f

        private fun mix(from: Float, to: Float, at: Float) = from + (to - from) * at

        private fun ramp(value: Float, from: Float, to: Float) = ((value - from) / (to - from)).coerceIn(0f, 1f)

        // Away at once and easing into place, with nothing past the end.
        private val OPEN = Motion.OUT

        // Away at once, without being over in the first few frames.
        private val CLOSE = DecelerateInterpolator()
    }
}
