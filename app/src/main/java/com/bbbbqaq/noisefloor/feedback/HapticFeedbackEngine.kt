package com.bbbbqaq.noisefloor.feedback

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticFeedbackEngine(context: Context) {

    @Volatile
    var enabled: Boolean = true

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private val supportsTickPrimitive: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) == true
        }.getOrDefault(false)
    } else false

    private val supportsClickPrimitive: Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) == true
        }.getOrDefault(false)
    } else false

    fun ratchetTick(strength: Float = 0.34f) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTickPrimitive) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, strength.coerceIn(0.15f, 0.7f))
                    .compose()
                vib.vibrate(effect)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(6L, (strength * 180f).toInt().coerceIn(40, 140)))
            }
        }
    }

    fun stationLock() {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClickPrimitive) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
                    .compose()
                vib.vibrate(effect)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(13L, 148))
            }
        }
    }

    fun buttonTap() {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsClickPrimitive) {
                val effect = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.48f)
                    .compose()
                vib.vibrate(effect)
            } else {
                vib.vibrate(VibrationEffect.createOneShot(8L, 108))
            }
        }
    }
}
