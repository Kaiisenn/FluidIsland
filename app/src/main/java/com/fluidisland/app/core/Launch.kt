package com.fluidisland.app.core

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.palette.graphics.Palette

/** Starting things from an overlay window (which has background-activity-start privileges while it is visible). */
object Launch {
    fun fire(pi: PendingIntent?): Boolean {
        if (pi == null) return false
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic()
                opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                pi.send(opts.toBundle())
            } else {
                pi.send()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openPackage(ctx: Context, pkg: String?): Boolean {
        if (pkg.isNullOrEmpty()) return false
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Tap on an activity: its own content intent first, then the owning app. */
    fun openActivity(ctx: Context, a: IslandActivity) {
        if (fire(a.contentIntent)) return
        openPackage(ctx, a.packageName)
    }
}

object Bitmaps {
    private val iconCache = LruCache<String, Bitmap>(40)

    fun fromDrawable(d: Drawable?, size: Int = 96): Bitmap? {
        if (d == null) return null
        return try {
            val iw = if (d.intrinsicWidth > 0) d.intrinsicWidth else size
            val ih = if (d.intrinsicHeight > 0) d.intrinsicHeight else size
            val scale = size.toFloat() / maxOf(iw, ih).toFloat()
            val bw = (iw * scale).toInt().coerceAtLeast(1)
            val bh = (ih * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, bw, bh)
            d.draw(canvas)
            bmp
        } catch (e: Throwable) {
            null
        }
    }

    fun scaleDown(src: Bitmap?, max: Int): Bitmap? {
        if (src == null) return null
        if (src.width <= max && src.height <= max) return src
        return try {
            val k = max.toFloat() / maxOf(src.width, src.height).toFloat()
            Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
        } catch (e: Throwable) {
            src
        }
    }

    fun appIcon(ctx: Context, pkg: String?): Bitmap? {
        if (pkg.isNullOrEmpty()) return null
        iconCache.get(pkg)?.let { return it }
        return try {
            val bmp = fromDrawable(ctx.packageManager.getApplicationIcon(pkg), 96)
            if (bmp != null) iconCache.put(pkg, bmp)
            bmp
        } catch (e: Exception) {
            null
        }
    }

    fun appLabel(ctx: Context, pkg: String?): String {
        if (pkg.isNullOrEmpty()) return ""
        return try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }
}

object ColorExtractor {
    private const val CYAN = 0xFF00E5FF.toInt()

    fun accentOf(src: Bitmap?, fallback: Int = CYAN): Int {
        if (src == null) return fallback
        return try {
            val small = if (src.width > 64 || src.height > 64) Bitmap.createScaledBitmap(src, 48, 48, true) else src
            val p = Palette.from(small).maximumColorCount(12).generate()
            val sw = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.mutedSwatch ?: p.dominantSwatch
            if (sw == null) fallback else vivid(sw.rgb)
        } catch (e: Throwable) {
            fallback
        }
    }

    /** Keeps the hue but makes sure the colour is bright enough to read on a black island. */
    fun vivid(c: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[1] = hsv[1].coerceAtLeast(0.35f)
        hsv[2] = hsv[2].coerceAtLeast(0.75f)
        return Color.HSVToColor(hsv)
    }
}
