package com.supernova.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import com.supernova.launcher.R
import com.supernova.launcher.ui.settings.Choice
import com.supernova.launcher.ui.settings.SettingItem
import com.supernova.launcher.ui.settings.SettingsSection
import java.lang.ref.WeakReference
import java.util.WeakHashMap

// The Developer options page: the folder animation and layout values, and
// the layout outlines switch. Every change is saved at once and used by the
// next folder opened.
internal object DevOptions {
    // pick shows a choice menu; refresh redraws the values; open goes to a page.
    fun sections(
        context: Context,
        pick: (Choice) -> Unit,
        refresh: () -> Unit,
        open: (Int) -> Unit
    ): List<SettingsSection> {
        fun now() = FolderTuning.load(context)
        fun change(next: (FolderTuning) -> FolderTuning) = next(now()).save(context)

        fun slider(
            title: Int, min: Int, max: Int, step: Int, unit: String,
            get: (FolderTuning) -> Int, set: FolderTuning.(Int) -> FolderTuning
        ) = SettingItem.Slider(
            title, min = min, max = max, step = step,
            get = { get(now()) },
            set = { value -> change { it.set(value) } },
            display = { "$it$unit" }
        )

        fun choice(
            title: Int, names: List<String>,
            get: (FolderTuning) -> Int, set: FolderTuning.(Int) -> FolderTuning
        ) = SettingItem.Row(
            title,
            subtitle = { names.getOrNull(get(now())) },
            onClick = {
                pick(Choice(title, names, get(now()), { index ->
                    change { it.set(index) }
                    refresh()
                }))
            }
        )

        fun page(title: Int, vararg items: SettingItem) = SettingsSection(title, items.toList())

        val pages = listOf(
            page(
                R.string.dev_page_animation,
                slider(R.string.dev_open_duration, 100, 1200, 10, " ms", { it.openMs }) { copy(openMs = it) },
                slider(R.string.dev_close_duration, 80, 1000, 10, " ms", { it.closeMs }) { copy(closeMs = it) },
                choice(R.string.dev_open_curve, FolderTuning.CURVE_NAMES, { it.openCurve }) { copy(openCurve = it) },
                choice(R.string.dev_close_curve, FolderTuning.CURVE_NAMES, { it.closeCurve }) { copy(closeCurve = it) },
                slider(R.string.dev_app_start, 5, 90, 5, "%", { it.appStartPct }) { copy(appStartPct = it) }
            ),
            page(
                R.string.dev_page_zoom,
                slider(R.string.dev_zoom_scale, 40, 900, 10, "%", { it.zoomHomePct }) { copy(zoomHomePct = it) },
                choice(R.string.dev_surround, FolderTuning.SURROUND_NAMES, { it.surround }) { copy(surround = it) },
                slider(R.string.dev_zoom_fade, 10, 100, 5, "%", { it.zoomFadePct }) { copy(zoomFadePct = it) }
            ),
            page(
                R.string.dev_page_bloom,
                slider(R.string.dev_bloom_home, 70, 100, 1, "%", { it.bloomHomePct }) { copy(bloomHomePct = it) },
                slider(R.string.dev_home_fade, 30, 100, 5, "%", { it.homeFadePct }) { copy(homeFadePct = it) }
            ),
            page(
                R.string.dev_page_title,
                slider(R.string.dev_title_size, 18, 44, 1, " sp", { it.titleSp }) { copy(titleSp = it) },
                slider(R.string.dev_title_gap, 0, 80, 2, " dp", { it.titleGapDp }) { copy(titleGapDp = it) },
                slider(R.string.dev_row_gap, 0, 48, 2, " dp", { it.rowGapDp }) { copy(rowGapDp = it) },
                slider(R.string.dev_grid_width, 55, 90, 1, "%", { it.gridWidthPct }) { copy(gridWidthPct = it) }
            ),
            page(
                R.string.dev_page_position,
                slider(R.string.dev_follow, 0, 100, 5, "%", { it.followPct }) { copy(followPct = it) },
                slider(R.string.dev_top, 4, 30, 1, "%", { it.topPct }) { copy(topPct = it) },
                slider(R.string.dev_bottom, 55, 95, 1, "%", { it.bottomPct }) { copy(bottomPct = it) }
            ),
            page(
                R.string.dev_page_debug,
                SettingItem.Toggle(
                    R.string.dev_outlines,
                    get = { now().outlines },
                    set = { on ->
                        change { it.copy(outlines = on) }
                        refresh()
                    }
                )
            )
        )
        // The first page only links to the others.
        val index = SettingsSection(
            R.string.developer_options,
            pages.map { page -> SettingItem.Row(page.title, onClick = { open(page.title) }) }
        )
        return listOf(index) + pages
    }

    fun copyValues(context: Context) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("folder tuning", FolderTuning.load(context).describe()))
    }

    fun reset(context: Context) = FolderTuning().save(context)
}

// Draws every visible view's bounds, with its id, over a window: which view
// owns which space.
internal object LayoutOutlines {
    private val attached = WeakHashMap<View, Outlines>()

    fun sync(root: View) {
        val on = FolderTuning.load(root.context).outlines
        val shown = attached[root]
        if (on && shown == null) {
            val outlines = Outlines(WeakReference(root), root.resources.displayMetrics.density)
            outlines.setBounds(0, 0, FAR, FAR)
            attached[root] = outlines
            root.overlay.add(outlines)
        } else if (!on && shown != null) {
            shown.stop()
            root.overlay.remove(shown)
            attached.remove(root)
        }
    }

    private const val FAR = 20000
    private const val REDRAW_MS = 200L

    private class Outlines(private val root: WeakReference<View>, private val density: Float) : Drawable() {
        private val line = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = density
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8 * density
            setShadowLayer(2 * density, 0f, 0f, Color.BLACK)
        }
        private val colors = intArrayOf(Color.RED, Color.GREEN, Color.CYAN, Color.YELLOW, Color.MAGENTA)
        private val redraw = Runnable { invalidateSelf() }

        fun stop() = unscheduleSelf(redraw)

        override fun draw(canvas: Canvas) {
            val view = root.get() as? ViewGroup ?: return
            for (i in 0 until view.childCount) walk(canvas, view.getChildAt(i), 0f, 0f, 0)
            // Things move without a layout pass (sheets, animations).
            unscheduleSelf(redraw)
            scheduleSelf(redraw, SystemClock.uptimeMillis() + REDRAW_MS)
        }

        private fun walk(canvas: Canvas, view: View, atX: Float, atY: Float, depth: Int) {
            if (view.visibility != View.VISIBLE || view.alpha == 0f) return
            val x = atX + view.x
            val y = atY + view.y
            val color = colors[depth % colors.size]
            line.color = color
            canvas.drawRect(x, y, x + view.width, y + view.height, line)
            if (view.id != View.NO_ID) {
                val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
                if (name != null) {
                    text.color = color
                    canvas.drawText(name, x + 2 * density, y + (9 + depth % 3 * 8) * density, text)
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    walk(canvas, view.getChildAt(i), x - view.scrollX, y - view.scrollY, depth + 1)
                }
            }
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
