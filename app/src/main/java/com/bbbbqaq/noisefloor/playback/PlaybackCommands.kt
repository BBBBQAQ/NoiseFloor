@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.os.Bundle
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand

/** 前台 UI 与 MediaSessionService 之间的自定义命令常量 */
object PlaybackCommands {
    const val ACTION_SET_SKIP_SILENCE = "com.bbbbqaq.noisefloor.SET_SKIP_SILENCE"
    const val ACTION_SET_VOICE_BOOST = "com.bbbbqaq.noisefloor.SET_VOICE_BOOST"
    const val ARG_ENABLED = "enabled"

    val SET_SKIP_SILENCE = SessionCommand(ACTION_SET_SKIP_SILENCE, Bundle.EMPTY)
    val SET_VOICE_BOOST = SessionCommand(ACTION_SET_VOICE_BOOST, Bundle.EMPTY)
}
