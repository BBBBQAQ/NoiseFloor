package com.bbbbqaq.noisefloor.playback

import androidx.media3.common.PlaybackException

/**
 * 播客单集播放失败的原因文案：按 Media3 错误码粗分为网络、音源不可用、格式不支持三类，
 * 其余归为通用失败。独立成纯函数（只读错误码整数，不依赖播放器状态），便于单测穷举各分支。
 */
fun playbackErrorCopy(errorCode: Int): String = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "网络不太好，这一集没加载出来"
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "音源暂时不可用，这一集没加载出来"
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "这一集的音频格式不支持"
    else -> "这一集没加载出来"
}
