package com.supernova.launcher.ui

import android.app.Activity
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
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.lang.ref.WeakReference
import java.util.WeakHashMap

// Sliders for the folder animation and layout, and the layout outlines
// switch. Every change is saved at once and used by the next folder opened.
internal object DevOptions {
    fun show(context: Context) {
        var tuning = FolderTuning.load(context)
        val pad = (20 * context.resources.displayMetrics.density).toInt()
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }

        fun change(next: FolderTuning) {
            tuning = next
            next.save(context)
        }

        fun label(text: String) = TextView(context).apply {
            this.text = text
            setPadding(0, pad / 2, 0, 0)
            list.addView(this)
        }

        fun slider(name: String, min: Int, max: Int, step: Int, value: Int, unit: String, set: (Int) -> Unit) {
            val shown = label("$name: $value$unit")
            list.addView(SeekBar(context).apply {
                this.max = (max - min) / step
                progress = (value - min) / step
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val now = min + progress * step
                        shown.text = "$name: $now$unit"
                        set(now)
                    }

                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            })
        }

        fun choice(name: String, names: List<String>, value: Int, set: (Int) -> Unit) {
            label(name)
            list.addView(Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, names)
                setSelection(value)
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) =
                        set(position)

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
            })
        }

        fun header(text: String) = label(text).apply {
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, pad, 0, 0)
        }

        header("Home screen")
        choice("Surrounding items behind a Zoom folder", FolderTuning.SURROUND_NAMES, tuning.surround) {
            change(tuning.copy(surround = it))
        }

        header("Animations")
        slider("Open duration", 100, 1200, 10, tuning.openMs, " ms") { change(tuning.copy(openMs = it)) }
        slider("Close duration", 80, 1000, 10, tuning.closeMs, " ms") { change(tuning.copy(closeMs = it)) }
        choice("Open animation curve", FolderTuning.CURVE_NAMES, tuning.openCurve) {
            change(tuning.copy(openCurve = it))
        }
        choice("Close animation curve", FolderTuning.CURVE_NAMES, tuning.closeCurve) {
            change(tuning.copy(closeCurve = it))
        }
        slider("Apps start size", 5, 90, 5, tuning.appStartPct, "%") { change(tuning.copy(appStartPct = it)) }
        slider("Bloom: home shrinks to", 70, 100, 1, tuning.bloomHomePct, "%") {
            change(tuning.copy(bloomHomePct = it))
        }
        slider("Zoom scale", 120, 900, 10, tuning.zoomHomePct, "%") { change(tuning.copy(zoomHomePct = it)) }
        slider("Bloom: home fully faded at", 30, 100, 5, tuning.homeFadePct, "% of open") {
            change(tuning.copy(homeFadePct = it))
        }

        header("Folder")
        slider("Title size", 18, 44, 1, tuning.titleSp, " sp") { change(tuning.copy(titleSp = it)) }
        slider("Gap under title", 0, 80, 2, tuning.titleGapDp, " dp") { change(tuning.copy(titleGapDp = it)) }
        slider("Extra row spacing", 0, 48, 2, tuning.rowGapDp, " dp") { change(tuning.copy(rowGapDp = it)) }
        slider("Grid width", 55, 90, 1, tuning.gridWidthPct, "% of screen") {
            change(tuning.copy(gridWidthPct = it))
        }
        slider("Follow folder position", 0, 100, 5, tuning.followPct, "%") { change(tuning.copy(followPct = it)) }
        slider("Highest the title goes", 4, 30, 1, tuning.topPct, "% from top") {
            change(tuning.copy(topPct = it))
        }
        slider("Lowest the apps go", 55, 95, 1, tuning.bottomPct, "% from top") {
            change(tuning.copy(bottomPct = it))
        }

        header("Debug")
        list.addView(Switch(context).apply {
            text = "Show layout outlines and view names"
            isChecked = tuning.outlines
            setPadding(0, pad, 0, 0)
            setOnCheckedChangeListener { _, checked ->
                change(tuning.copy(outlines = checked))
                (context as? Activity)?.let { LayoutOutlines.sync(it.window.decorView) }
            }
        })

        MaterialAlertDialogBuilder(context)
            .setTitle("Developer options")
            .setView(ScrollView(context).apply { addView(list) })
            .setPositiveButton("Done", null)
            .setNeutralButton("Copy values") { _, _ ->
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("folder tuning", tuning.describe()))
            }
            .setNegativeButton("Reset") { _, _ ->
                FolderTuning().save(context)
                (context as? Activity)?.let { LayoutOutlines.sync(it.window.decorView) }
            }
            .show()
    }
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
