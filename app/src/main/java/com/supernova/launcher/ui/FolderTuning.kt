package com.supernova.launcher.ui

import android.animation.TimeInterpolator
import android.content.Context
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator

// The numbers behind the card-less folder (BLOOM and ZOOM), adjustable in
// Developer options. Kept in their own small file, outside the settings
// store and backups. The defaults here are what a fresh install gets.
internal data class FolderTuning(
    val openMs: Int = 300,
    val closeMs: Int = 220,
    val openCurve: Int = 0,
    val closeCurve: Int = 1,
    val appStartPct: Int = 25,
    val bloomHomePct: Int = 90,
    val zoomHomePct: Int = 720,
    val homeFadePct: Int = 80,
    val titleSp: Int = 30,
    val titleGapDp: Int = 32,
    val rowGapDp: Int = 12,
    val gridWidthPct: Int = 78,
    val followPct: Int = 40,
    val topPct: Int = 12,
    val bottomPct: Int = 80,
    val surround: Int = SURROUND_FADED,
    val outlines: Boolean = false,
    // ZOOM: how far into the opening the surrounding items finish changing.
    val zoomFadePct: Int = 80
) {
    fun save(context: Context) {
        prefs(context).edit()
            .putInt("openMs", openMs).putInt("closeMs", closeMs)
            .putInt("openCurve", openCurve).putInt("closeCurve", closeCurve)
            .putInt("appStartPct", appStartPct).putInt("bloomHomePct", bloomHomePct)
            .putInt("zoomHomePct", zoomHomePct).putInt("homeFadePct", homeFadePct)
            .putInt("titleSp", titleSp).putInt("titleGapDp", titleGapDp)
            .putInt("rowGapDp", rowGapDp).putInt("gridWidthPct", gridWidthPct)
            .putInt("followPct", followPct).putBoolean("outlines", outlines)
            .putInt("zoomFadePct", zoomFadePct)
            .putInt("topPct", topPct).putInt("bottomPct", bottomPct).putInt("surround", surround)
            .apply()
    }

    fun describe(): String = toString() +
        " open=" + CURVE_NAMES.getOrElse(openCurve) { "?" } +
        " close=" + CURVE_NAMES.getOrElse(closeCurve) { "?" }

    companion object {
        const val SURROUND_VISIBLE = 0
        const val SURROUND_FADED = 1
        const val SURROUND_DARKENED = 2
        const val SURROUND_FADE_OUT = 3
        val SURROUND_NAMES = listOf("Fully visible", "Faded", "Darkened background", "Fade out")

        val CURVE_NAMES = listOf(
            "Smooth (launcher)", "Decelerate", "Strong decelerate",
            "Ease in-out", "Emphasized", "Overshoot", "Linear"
        )

        fun curve(index: Int): TimeInterpolator = when (index) {
            1 -> DecelerateInterpolator()
            2 -> DecelerateInterpolator(2f)
            3 -> PathInterpolator(0.4f, 0f, 0.2f, 1f)
            4 -> PathInterpolator(0.2f, 0f, 0f, 1f)
            5 -> OvershootInterpolator(1.1f)
            6 -> LinearInterpolator()
            else -> Motion.OUT
        }

        private fun prefs(context: Context) =
            context.getSharedPreferences("folder_tuning", Context.MODE_PRIVATE)

        fun load(context: Context): FolderTuning {
            val p = prefs(context)
            val d = FolderTuning()
            return FolderTuning(
                p.getInt("openMs", d.openMs), p.getInt("closeMs", d.closeMs),
                p.getInt("openCurve", d.openCurve), p.getInt("closeCurve", d.closeCurve),
                p.getInt("appStartPct", d.appStartPct), p.getInt("bloomHomePct", d.bloomHomePct),
                p.getInt("zoomHomePct", d.zoomHomePct), p.getInt("homeFadePct", d.homeFadePct),
                p.getInt("titleSp", d.titleSp), p.getInt("titleGapDp", d.titleGapDp),
                p.getInt("rowGapDp", d.rowGapDp), p.getInt("gridWidthPct", d.gridWidthPct),
                p.getInt("followPct", d.followPct), p.getInt("topPct", d.topPct),
                p.getInt("bottomPct", d.bottomPct), p.getInt("surround", d.surround),
                p.getBoolean("outlines", d.outlines),
                p.getInt("zoomFadePct", d.zoomFadePct)
            )
        }
    }
}
