package com.bbbbqaq.noisefloor

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.bbbbqaq.noisefloor.data.AppGraph
import com.bbbbqaq.noisefloor.data.PlayerSettings
import com.bbbbqaq.noisefloor.feedback.HapticFeedbackEngine
import com.bbbbqaq.noisefloor.feedback.SoundFeedbackEngine
import com.bbbbqaq.noisefloor.ui.screen.TunerScreen
import com.bbbbqaq.noisefloor.ui.theme.PocketFmTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bbbbqaq.noisefloor.ui.materials.OpticalMaterialEngine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: the Compose surface paints behind both bars, so the platform's
        // automatic contrast scrim would only add a grey band over it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        applyLegacyNavigationBar(isDark = false)

        setContent {
            val settingsStore = remember { AppGraph.settingsStore(applicationContext) }
            val scope = rememberCoroutineScope()
            var settings by remember { mutableStateOf(PlayerSettings()) }

            // 任务 3：启动时从 DataStore 恢复偏好设置；之后每次修改立即落盘
            LaunchedEffect(Unit) {
                val stored = runCatching { settingsStore.settings.first() }.getOrNull()
                if (stored != null) settings = stored
            }

            val haptics = remember { HapticFeedbackEngine(applicationContext) }
            val sounds = remember { SoundFeedbackEngine(applicationContext) }

            // 预热另一套主题的材质贴图（后台线程）：设置里切换深浅色时直接命中缓存，不再掉帧
            LaunchedEffect(settings.darkThemeEnabled) {
                withContext(Dispatchers.Default) {
                    runCatching { OpticalMaterialEngine.prewarm(!settings.darkThemeEnabled) }
                }
            }

            LaunchedEffect(settings.hapticsEnabled) { haptics.enabled = settings.hapticsEnabled }
            LaunchedEffect(settings.clickSoundEnabled) { sounds.clicksEnabled = settings.clickSoundEnabled }
            LaunchedEffect(settings.fmStaticEnabled) { sounds.staticEnabled = settings.fmStaticEnabled }

            LaunchedEffect(settings.darkThemeEnabled) {
                // 切换深浅色时只翻转系统栏图标的明暗外观，不再重复调用 enableEdgeToEdge：
                // 后者会重设 decorFitsSystemWindows 与窗口 flag，触发整窗 relayout 和
                // insets 重分发（实测带来一帧 ~50ms 的 GPU 卡顿）。onCreate 里已经
                // 设过 edge-to-edge 与透明栏，这里只更新图标颜色即可。
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !settings.darkThemeEnabled
                controller.isAppearanceLightNavigationBars = !settings.darkThemeEnabled
                applyLegacyNavigationBar(isDark = settings.darkThemeEnabled)
            }

            DisposableEffect(Unit) {
                onDispose { sounds.release() }
            }

            PocketFmTheme(darkTheme = settings.darkThemeEnabled) {
                TunerScreen(
                    settings = settings,
                    onUpdateSettings = { next ->
                        settings = next
                        scope.launch { settingsStore.save(next) }
                    },
                    haptics = haptics,
                    sounds = sounds
                )
            }
        }
    }

    /**
     * Android 9(P) 及以下的导航栏不支持真正的透明沉浸：enableEdgeToEdge 把导航栏设为透明后，
     * 系统会在底部叠一层灰蒙/黑色，和页面底色接不上。这里在低版本直接把导航栏铺成与页面
     * 一致的底色（内容仍通过 navigationBarsPadding 避让）；Android 10 起保持透明。
     */
    private fun applyLegacyNavigationBar(isDark: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            window.navigationBarColor = if (isDark) {
                Color.parseColor("#191B1E")
            } else {
                Color.parseColor("#F4F3EF")
            }
        }
    }

}
