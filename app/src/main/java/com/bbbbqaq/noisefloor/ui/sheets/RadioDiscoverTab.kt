package com.bbbbqaq.noisefloor.ui.sheets

// 从 LibrarySheet.kt 拆出的「电台广场」子页：Radio Browser 国内电台搜索与分类浏览。

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.AppMode
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.formatChannel
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastDirectory
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.RssAddResult
import com.bbbbqaq.noisefloor.data.radio.RadioBrowserClient
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.components.MatteGrainSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import java.text.SimpleDateFormat
import java.util.Locale
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.horizontalPanelTransform
import com.bbbbqaq.noisefloor.ui.theme.inlineSwapTransform

/** 调频FM发现分类：沿用播客发现页的分类胶囊布局；所有分类都限定国内广播（countrycode=CN） */
private data class RadioCategory(val label: String, val tag: String = "")

/** 调频FM 只收录国内（中国大陆）广播电台 */
private const val RADIO_COUNTRY_CODE = "CN"

private val radioCategories = listOf(
    RadioCategory("国内电台"),
    RadioCategory("新闻", tag = "news"),
    RadioCategory("音乐", tag = "music"),
    RadioCategory("交通", tag = "traffic"),
    RadioCategory("古典", tag = "classical"),
    RadioCategory("爵士", tag = "jazz"),
    RadioCategory("谈话", tag = "talk")
)

/** 调频FM在线电台广场：布局与播客发现页一致（搜索 + 分类胶囊 + 封面列表 + 详情弹窗） */
@Composable
internal fun ColumnScope.RadioDiscoverTab(
    subscribedUrls: Set<String>,
    onSubscribe: suspend (RadioStation) -> String?
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var activeQuery by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableIntStateOf(0) }
    var reloadTick by remember { mutableIntStateOf(0) }
    // 首帧即取内存缓存（默认「国内电台」分类），重进广场/切回分类不闪「正在读取…」
    val cachedDefaultAtStart = remember {
        RadioBrowserClient.peekSearch(
            countryCode = RADIO_COUNTRY_CODE,
            tag = radioCategories.first().tag,
            limit = 40
        )
    }
    var items by remember { mutableStateOf<List<RadioStation>>(cachedDefaultAtStart.orEmpty()) }
    var isLoading by remember { mutableStateOf(cachedDefaultAtStart == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var subscribingId by remember { mutableStateOf<String?>(null) }
    var detailItem by remember { mutableStateOf<RadioStation?>(null) }

    LaunchedEffect(selectedCategory, activeQuery, reloadTick) {
        val keyword = activeQuery
        val cat = radioCategories.getOrElse(selectedCategory) { radioCategories.first() }
        error = null
        feedback = null
        // 命中缓存（10 分钟 TTL）：直接展示，不重复请求也不显示加载态；未命中才走网络
        val cached = if (keyword.isNullOrBlank()) {
            RadioBrowserClient.peekSearch(
                countryCode = RADIO_COUNTRY_CODE,
                tag = cat.tag,
                limit = 40
            )
        } else {
            RadioBrowserClient.peekSearch(
                query = keyword,
                countryCode = RADIO_COUNTRY_CODE,
                limit = 40
            )
        }
        if (cached != null) {
            items = cached
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        val result = if (keyword.isNullOrBlank()) {
            RadioBrowserClient.search(
                countryCode = RADIO_COUNTRY_CODE,
                tag = cat.tag,
                limit = 40
            )
        } else {
            RadioBrowserClient.search(
                query = keyword,
                countryCode = RADIO_COUNTRY_CODE,
                limit = 40
            )
        }
        result.onSuccess { list ->
            items = list
            if (list.isEmpty()) error = "没有找到相关电台，换个关键词试试"
        }.onFailure { err ->
            items = emptyList()
            error = err.message?.takeIf { it.isNotBlank() } ?: "无法读取在线电台目录"
        }
        isLoading = false
    }

    fun runSearch() {
        val keyword = query.trim()
        activeQuery = keyword.ifBlank { null }
        selectedCategory = if (keyword.isBlank()) 0 else -1
        reloadTick += 1
    }

    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
        // 搜索框 + 搜索按钮
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.surfaceElev)
                    .border(
                        0.8.dp,
                        palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.30f else 0.20f),
                        RoundedCornerShape(9.dp)
                    )
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索国内电台，如：新闻、音乐",
                        color = palette.inkMuted.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    enabled = subscribingId == null,
                    singleLine = true,
                    textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.accentInk),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.coral)
                    .clickable { runSearch() }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "搜索", color = Color(0xFFFDFAF7), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 分类标签
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(radioCategories) { idx, cat ->
                val selected = idx == selectedCategory
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (selected) palette.accentInk.copy(alpha = if (palette.isDark) 0.20f else 0.12f) else palette.badgeBg
                        )
                        .softClick(cornerRadius = 99.dp) {
                            if (subscribingId == null) {
                                selectedCategory = idx
                                activeQuery = null
                                query = ""
                                reloadTick += 1
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = cat.label,
                        color = if (selected) palette.accentInk else palette.inkSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        LibraryHint(
            when {
                activeQuery != null -> "搜索「${activeQuery.orEmpty()}」· 结果来自国内电台目录"
                selectedCategory <= 0 -> "国内电台 · 按人气排序"
                else -> "国内电台 · ${radioCategories.getOrNull(selectedCategory)?.label.orEmpty()}"
            }
        )

        if (feedback != null) {
            Text(
                text = feedback.orEmpty(),
                color = palette.accentInk,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "正在读取在线电台目录…", color = palette.inkMuted, fontSize = 12.5.sp)
                }
            }

            error != null -> {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = error.orEmpty(),
                            color = palette.inkMuted,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LibraryPill(label = "重新加载", highlighted = true, onClick = { reloadTick += 1 })
                    }
                }
            }

            else -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(items, key = { it.id }) { st ->
                        val subscribed = subscribedUrls.any { it.equals(st.streamUrl, ignoreCase = true) }
                        val isSubscribing = subscribingId == st.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .softClick(enabled = subscribingId == null, cornerRadius = 10.dp) { detailItem = st }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(
                                url = st.favicon,
                                modifier = Modifier.size(46.dp),
                                cornerRadius = 11.dp,
                                contentDescription = st.name,
                                fallback = {
                                    DiscoverMonogram(
                                        name = st.name,
                                        genre = st.tags,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = st.name,
                                    color = palette.inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = st.subtitle(),
                                    color = palette.inkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            LibraryPill(
                                label = when {
                                    subscribed -> "已订阅"
                                    isSubscribing -> "订阅中…"
                                    else -> "订阅"
                                },
                                highlighted = !subscribed && !isSubscribing,
                                enabled = !subscribed && subscribingId == null,
                                onClick = {
                                    if (!subscribed && subscribingId == null) {
                                        scope.launch {
                                            subscribingId = st.id
                                            feedback = null
                                            val err = onSubscribe(st)
                                            if (err != null) feedback = err
                                            subscribingId = null
                                        }
                                    }
                                }
                            )
                        }
                        HairlineDivider()
                    }
                }
            }
        }
    }

    detailItem?.let { selected ->
        val subscribed = subscribedUrls.any { it.equals(selected.streamUrl, ignoreCase = true) }
        RadioDetailDialog(
            initial = selected,
            alreadySubscribed = subscribed,
            onSubscribe = onSubscribe,
            onSubscribed = {
                feedback = "已订阅「${selected.name}」"
                detailItem = null
            },
            onDismiss = { detailItem = null }
        )
    }
}

