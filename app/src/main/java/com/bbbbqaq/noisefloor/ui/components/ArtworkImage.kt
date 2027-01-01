package com.bbbbqaq.noisefloor.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bbbbqaq.noisefloor.data.images.ArtworkLoader

/**
 * 播客封面：加载中或失败时回退到 [fallback]（单字色块），成功后用 ContentScale.Crop 铺满。
 * 尺寸由调用方的 modifier 决定，圆角默认与列表封面一致（11dp）。
 */
@Composable
fun ArtworkImage(
    url: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 11.dp,
    contentDescription: String? = null,
    fallback: @Composable () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf(ArtworkLoader.peek(url)) }
    LaunchedEffect(url) {
        val loaded = ArtworkLoader.load(context.applicationContext, url)
        if (loaded != null) bitmap = loaded
    }
    Box(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        val current: Bitmap? = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            fallback()
        }
    }
}
