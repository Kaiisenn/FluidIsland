package com.fluidisland.app.core

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object Haptics {
    private fun vibrator(ctx: Context): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (e: Exception) {
        null
    }

    fun play(ctx: Context, kind: HapticKind) {
        val v = vibrator(ctx) ?: return
        if (!v.hasVibrator()) return
        try {
            val effect = if (Build.VERSION.SDK_INT >= 29) {
                when (kind) {
                    HapticKind.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    HapticKind.SOFT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    HapticKind.HEAVY -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                }
            } else {
                when (kind) {
                    HapticKind.TICK -> VibrationEffect.createOneShot(8, 70)
                    HapticKind.SOFT -> VibrationEffect.createOneShot(14, 110)
                    HapticKind.HEAVY -> VibrationEffect.createOneShot(24, 200)
                }
            }
            v.vibrate(effect)
        } catch (e: Exception) {
            // ignore
        }
    }
}
