package com.bbbbqaq.noisefloor.ui.sheets

// 从 LibrarySheet.kt 拆出的「发现」子页：Apple Podcasts 推荐榜 / 关键词搜索 / RSS 手动添加。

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
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastDirectory
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastCatalog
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

/** 推荐分类：热门榜走苹果中文区 Top 榜，其余走播客目录关键词搜索 */
private val discoverCategories: List<Pair<String, String?>> = listOf(
    "热门榜" to null,
    "故事" to "故事",
    "商业" to "商业",
    "科技" to "科技",
    "文化" to "文化",
    "健康" to "健康",
    "音乐" to "音乐",
    "教育" to "教育",
    "喜剧" to "喜剧"
)

/**
 * 发现页：直接浏览 Apple Podcasts 中文区推荐列表，无需手动找 RSS。
 * 点「订阅」即解析该节目 RSS 并自动落位 FM 频段；页尾保留「手动添加 RSS」入口兜底。
 */
@Composable
internal fun ColumnScope.DiscoverTab(
    allShows: List<PodcastShow>,
    onSubscribe: suspend (DiscoverPodcast) -> RssAddResult,
    onOpenManualRss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var activeKeyword by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableIntStateOf(0) }
    var reloadTick by remember { mutableIntStateOf(0) }
    // 首帧即取内存缓存：10 分钟内重进发现页/切回分类不再闪「正在读取…」
    val cachedTopAtStart = remember { ApplePodcastDirectory.peekTop() }
    var items by remember { mutableStateOf<List<DiscoverPodcast>>(cachedTopAtStart.orEmpty()) }
    var isLoading by remember { mutableStateOf(cachedTopAtStart == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var subscribingId by remember { mutableStateOf<String?>(null) }
    var detailItem by remember { mutableStateOf<DiscoverPodcast?>(null) }

    LaunchedEffect(activeKeyword, reloadTick) {
        val keyword = activeKeyword
        error = null
        feedback = null
        // 命中缓存（10 分钟 TTL）：直接展示，不重复请求也不显示加载态；未命中才走网络
        val cached = if (keyword.isNullOrBlank()) {
            ApplePodcastDirectory.peekTop()
        } else {
            ApplePodcastDirectory.peekSearch(keyword)
        }
        if (cached != null) {
            items = cached
            isLoading = false
            return@LaunchedEffect
        }
        isLoading = true
        val result = if (keyword.isNullOrBlank()) ApplePodcastDirectory.top() else ApplePodcastDirectory.search(keyword)
        result
            .onSuccess { list ->
                items = list
                if (list.isEmpty()) error = "没有找到相关播客，换个关键词试试"
            }
            .onFailure { err ->
                items = emptyList()
                error = err.message?.takeIf { it.isNotBlank() } ?: "无法读取 Apple Podcasts 推荐列表"
            }
        isLoading = false
    }

    fun runSearch() {
        val keyword = query.trim()
        activeKeyword = keyword.ifBlank { null }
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
                        text = "搜索播客，如：故事、科技、商业",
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
                Text(
                    text = "搜索",
                    color = Color(0xFFFDFAF7),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 分类标签
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(discoverCategories) { idx, (label, keyword) ->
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
                                activeKeyword = keyword
                                query = keyword.orEmpty()
                                reloadTick += 1
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = label,
                        color = if (selected) palette.accentInk else palette.inkSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        LibraryHint(
            if (activeKeyword == null) {
                "Apple Podcasts 热门榜"
            } else {
                "搜索「${activeKeyword.orEmpty()}」· 结果来自 Apple Podcasts 播客目录"
            }
        )

        if (feedback != null) {
            val (message, isError) = feedback ?: ("" to false)
            Text(
                text = message,
                color = if (isError) palette.coral else palette.accentInk,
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
                    Text(text = "正在读取 Apple Podcasts…", color = palette.inkMuted, fontSize = 12.5.sp)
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
                    items(items, key = { "discover_${it.collectionId}" }) { item ->
                        val subscribedShow = allShows.firstOrNull { show ->
                            show.feedUrl != null && (
                                show.feedUrl == item.feedUrl ||
                                    show.feedUrl == ApplePodcastCatalog.lookupUrl(item.collectionId) ||
                                    show.showName == item.name
                                )
                        }
                        val isSubscribing = subscribingId == item.collectionId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .softClick(enabled = subscribingId == null, cornerRadius = 10.dp) { detailItem = item }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(
                                url = item.artworkUrl,
                                modifier = Modifier.size(46.dp),
                                cornerRadius = 11.dp,
                                contentDescription = item.name,
                                fallback = {
                                    DiscoverMonogram(
                                        name = item.name,
                                        genre = item.genre,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = palette.inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = buildString {
                                        append(item.artist).append(" · ").append(item.genre)
                                        item.episodeCount?.let { append(" · ").append(it).append(" 集") }
                                    },
                                    color = palette.inkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.summary.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = item.summary,
                                        color = palette.inkMuted.copy(alpha = 0.82f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            LibraryPill(
                                label = when {
                                    subscribedShow != null -> "已订阅"
                                    isSubscribing -> "订阅中…"
                                    else -> "订阅"
                                },
                                highlighted = subscribedShow == null && !isSubscribing,
                                onClick = {
                                    if (subscribedShow == null && subscribingId == null) {
                                        scope.launch {
                                            subscribingId = item.collectionId
                                            feedback = null
                                            when (val result = onSubscribe(item)) {
                                                is RssAddResult.Success -> feedback =
                                                    "已订阅「${result.show.showName}」" to false
                                                is RssAddResult.Failure -> feedback =
                                                    "订阅失败：${result.message}" to true
                                            }
                                            subscribingId = null
                                        }
                                    }
                                }
                            )
                        }
                        HairlineDivider()
                    }
                    item(key = "discover_manual_rss") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "没找到想要的？手动添加 RSS 订阅",
                                color = palette.inkMuted,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "›",
                                color = palette.accentInk,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onOpenManualRss)
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    detailItem?.let { selected ->
        val subscribed = allShows.any { show ->
            show.feedUrl != null && (
                show.feedUrl == selected.feedUrl ||
                    show.feedUrl == ApplePodcastCatalog.lookupUrl(selected.collectionId) ||
                    show.showName == selected.name
                )
        }
        DiscoverDetailDialog(
            initial = selected,
            alreadySubscribed = subscribed,
            onSubscribe = onSubscribe,
            onSubscribed = { result ->
                feedback = "已订阅「${result.show.showName}」" to false
                detailItem = null
            },
            onDismiss = { detailItem = null }
        )
    }
}

/** 推荐列表封面兜底：分类取色 + 首字（无封面、加载中或加载失败时显示） */
@Composable
internal fun DiscoverMonogram(name: String, genre: String, modifier: Modifier = Modifier) {
    val palette = LocalPocketPalette.current
    val glyph = name.trim().firstOrNull()?.toString() ?: "播"
    val tones = listOf(palette.accentSoft, palette.sage, palette.coral, palette.inkSecondary)
    val tone = tones[abs((genre + name).hashCode()) % tones.size]
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(tone.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            color = tone,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** 订阅页顶部入口：添加 RSS 订阅 */
@Composable
internal fun RssAddEntry(label: String = "添加 RSS 订阅", onClick: () -> Unit) {
    val palette = LocalPocketPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.badgeBg)
            .softClick(cornerRadius = 10.dp, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "+",
            color = palette.accentInk,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            color = palette.inkPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "›",
            color = palette.inkMuted,
            fontSize = 16.sp
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
}

/** 添加 RSS 订阅弹窗：输入地址 → 抓取解析 → 成功关闭并提示落位频点，失败保留输入并给出原因 */
@Composable
internal fun RssAddDialog(
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> RssAddResult,
    onSuccess: (RssAddResult.Success) -> Unit
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    PocketDialog(
        onDismissRequest = onDismiss,
        dismissEnabled = !isSubmitting
    ) { animateClose ->
        fun submit() {
            if (isSubmitting) return
            error = null
            isSubmitting = true
            scope.launch {
                when (val result = onSubmit(url)) {
                    is RssAddResult.Success -> {
                        isSubmitting = false
                        // 成功：先让弹窗柔和退场，再通知宿主切页并提示落位频点
                        animateClose { onSuccess(result) }
                    }
                    is RssAddResult.Failure -> {
                        isSubmitting = false
                        error = result.message
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.sheetBg)
                .border(
                    0.65.dp,
                    palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.30f else 0.20f),
                    RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Text(
                text = "添加 RSS 订阅",
                color = palette.inkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceElev)
                    .border(
                        0.8.dp,
                        if (error != null) palette.coral.copy(alpha = 0.6f)
                        else palette.bezelOuterStroke.copy(alpha = 0.28f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                if (url.isEmpty()) {
                    Text(
                        text = "https://example.com/feed.xml",
                        color = palette.inkMuted.copy(alpha = 0.6f),
                        fontSize = 13.5.sp
                    )
                }
                BasicTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        if (error != null) error = null
                    },
                    enabled = !isSubmitting,
                    singleLine = true,
                    textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(palette.accentInk),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AnimatedVisibility(
                visible = error != null,
                enter = fadeIn(tween(160, easing = PocketMotion.Standard)) +
                    expandVertically(tween(200, easing = PocketMotion.EmphasizedDecel)),
                exit = fadeOut(tween(100, easing = PocketMotion.Standard)) +
                    shrinkVertically(tween(160, easing = PocketMotion.Standard))
            ) {
                Column {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = error.orEmpty(),
                        color = palette.coral,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(palette.badgeBg)
                        .clickable(enabled = !isSubmitting) { animateClose {} }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "取消",
                        color = palette.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (isSubmitting) palette.coral.copy(alpha = 0.55f) else palette.coral
                        )
                        .clickable(enabled = !isSubmitting) { submit() }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (isSubmitting) "解析中…" else "订阅",
                        color = Color(0xFFFDFAF7),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
