package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.AppMode
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.audioIdentity
import com.bbbbqaq.noisefloor.data.dedupeShows
import com.bbbbqaq.noisefloor.data.download.DownloadState
import com.bbbbqaq.noisefloor.data.download.formatBytes
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.publishedAgeMinutes
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.RssAddResult
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.ui.components.MatteGrainSurface
import com.bbbbqaq.noisefloor.ui.components.softClick
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.horizontalPanelTransform

/**
 * 播客库 — 按用户真正管理的对象组织：
 *   在听  : 已开始但没听完的单集，按最近收听排列，点开续播；长按可查看单集 / 查看播客 / 移除列表
 *   更新  : 所有已订阅节目的最新一集，按发布时间从新到旧排列；长按可查看单集 / 查看播客
 *   订阅  : 已订阅节目封面宫格 — 点封面查看播客详情，长按菜单内「退订」取消订阅
 *   发现  : Apple Podcasts 推荐列表，直接订阅
 *   书签  : 跨单集的时间书签
 * 电台库（调频模式）的「订阅」页与在听 / 更新同一套无框分割线列表：点按看电台详情，长按菜单内「退订」。
 * 首标签只陈述「正在收听的内容」，与主屏当前波段无关。
 */
@Composable
fun LibrarySheet(
    appMode: AppMode,
    /** 空态引导直接落在「发现」页：跳过默认第一页 */
    startOnDiscover: Boolean = false,
    allShows: List<PodcastShow>,
    radioStations: List<RadioStation>,
    activeRadioId: String?,
    onPlayRadio: (RadioStation) -> Unit,
    onSubscribeRadio: suspend (RadioStation) -> String?,
    onUnsubscribeRadio: suspend (RadioStation) -> Boolean,
    bookmarks: List<BookmarkItem>,
    activeShowId: String?,
    activeEpisodeId: String?,
    episodeProgress: Map<String, Int>,
    episodeUpdatedAt: Map<String, Long>,
    onPlayEpisode: (PodcastShow, PodcastEpisode) -> Unit,
    /** 长按菜单「查看单集」：打开该单集的节目详情弹窗 */
    onOpenEpisodeNotes: (PodcastShow, PodcastEpisode) -> Unit,
    /** 从「在听」移除一集：清空续播进度（若正停在该集则同时归零播放位置） */
    onRemoveListening: (PodcastShow, PodcastEpisode) -> Unit,
    /** 撤销上一次移除：把该集续播点放回原位（不改变当前播放状态） */
    onRestoreListening: (PodcastShow, PodcastEpisode, Int) -> Unit,
    onJumpBookmark: (BookmarkItem) -> Unit,
    onDeleteBookmark: (BookmarkItem) -> Unit,
    onAddRssFeed: suspend (String) -> RssAddResult,
    onSubscribeDiscover: suspend (DiscoverPodcast) -> RssAddResult,
    onOpenShowDetail: (PodcastShow) -> Unit,
    onUnsubscribeShow: suspend (PodcastShow) -> Boolean,
    /** 单集下载状态流（episodeId -> 状态），在面板内部收集，避免进度刷新触发主屏重组 */
    downloadStatesFlow: StateFlow<Map<String, DownloadState>>,
    onDownloadEpisode: (PodcastShow, PodcastEpisode) -> Unit,
    onCancelDownload: (PodcastShow, PodcastEpisode) -> Unit,
    onDeleteDownload: (PodcastShow, PodcastEpisode) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val downloadStates by downloadStatesFlow.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddRssDialog by remember { mutableStateOf(false) }
    var rssFeedback by remember { mutableStateOf<String?>(null) }
    var radioDetailStation by remember { mutableStateOf<RadioStation?>(null) }
    // 刚从「在听」移除的一集：保留 5 秒撤销入口，避免误触后进度直接丢失
    var lastRemoved by remember { mutableStateOf<ListeningEntry?>(null) }
    // 退场动画期间仍需要原条目内容，单独保留最近一次被移除的记录
    var lastUndoShown by remember { mutableStateOf<ListeningEntry?>(null) }
    LaunchedEffect(lastRemoved) {
        if (lastRemoved != null) {
            lastUndoShown = lastRemoved
            delay(5000)
            lastRemoved = null
        }
    }
    // 关闭即通知宿主：全屏侧滑面板的退场动画由宿主的 FullScreenSidePanel 统一播放
    fun closeSheet() {
        onDismiss()
    }
    val subscriptionListState = rememberLazyGridState()
    // 宫格 / 电台订阅长按菜单「退订」后确认弹窗所指向的对象：保存快照，退订成功条目从列表消失时弹窗仍能播完退场动画
    var unsubscribeDialogShow by remember { mutableStateOf<PodcastShow?>(null) }
    var unsubscribeDialogStation by remember { mutableStateOf<RadioStation?>(null) }
    val isRadio = appMode == AppMode.RADIO
    val tabs = if (isRadio) listOf("订阅", "发现") else listOf("在听", "更新", "订阅", "发现", "下载", "书签")
    LaunchedEffect(appMode, startOnDiscover) {
        selectedTab = if (startOnDiscover) tabs.indexOf("发现").coerceAtLeast(0) else 0
    }
    // 发布时间只有相对描述（如「2 小时前」「昨天」），换算成距今年龄做稳定排序
    val nowMillis = remember { System.currentTimeMillis() }
    // 重复订阅同一订阅源（地址写法不同）只展示一份；同一段音频被重复发布也只展示一份
    val subscriptionShows = remember(allShows.toList()) { dedupeShows(allShows) }
    val updateEntries = remember(allShows.toList(), nowMillis) {
        subscriptionShows
            .mapNotNull { show ->
                val ep = show.episodes.firstOrNull() ?: return@mapNotNull null
                UpdateEntry(show, ep, publishedAgeMinutes(ep.publishedLabel, nowMillis))
            }
            .sortedBy { it.ageMinutes }
    }
    // 在听：进度落在 (0, 时长) 区间的单集；最近收听在前，同一时间按发布时间排序；按音频去重
    val listeningEntries = remember(allShows.toList(), episodeProgress, episodeUpdatedAt, nowMillis) {
        allShows
            .flatMap { show ->
                show.episodes.mapNotNull { ep ->
                    val pos = episodeProgress[ep.id] ?: 0
                    if (pos <= 0 || pos >= ep.durationSec) return@mapNotNull null
                    ListeningEntry(
                        show = show,
                        episode = ep,
                        positionSec = pos,
                        updatedAt = episodeUpdatedAt[ep.id] ?: 0L,
                        ageMinutes = publishedAgeMinutes(ep.publishedLabel, nowMillis)
                    )
                }
            }
            .sortedWith(
                compareByDescending<ListeningEntry> { it.updatedAt }
                    .thenBy { it.ageMinutes }
            )
            .distinctBy { audioIdentity(it.episode) }
    }

    // 下载页：仅展示库里仍存在的单集（退订 / 备份替换后残留记录已在宿主侧清理）
    val downloadEntries = remember(allShows.toList(), downloadStates) {
        dedupeShows(allShows)
            .flatMap { show ->
                show.episodes.mapNotNull { ep ->
                    downloadStates[ep.id]?.let { state -> DownloadEntry(show, ep, state) }
                }
            }
            .sortedWith(
                compareBy<DownloadEntry> { entry ->
                    when (entry.state) {
                        is DownloadState.Downloading -> 0
                        DownloadState.Queued -> 1
                        is DownloadState.Failed -> 2
                        is DownloadState.Completed -> 3
                    }
                }.thenByDescending { entry ->
                    (entry.state as? DownloadState.Completed)?.downloadedAt ?: 0L
                }
            )
    }
    val completedDownloads = downloadEntries.mapNotNull { it.state as? DownloadState.Completed }
    val activeDownloadCount = downloadEntries.count {
        it.state is DownloadState.Downloading || it.state is DownloadState.Queued
    }

    // 新订阅会插到列表顶部：滚动回顶部并短暂停留后自动收起反馈，避免与后续列表状态不一致
    LaunchedEffect(rssFeedback, selectedTab) {
        if (selectedTab == 2 && rssFeedback != null) {
            subscriptionListState.scrollToItem(0)
            delay(4000)
            rssFeedback = null
        }
    }

    MatteGrainSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 18.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            SheetHeader(if (isRadio) "电台库" else "播客库", ::closeSheet)
            Spacer(modifier = Modifier.height(16.dp))
            SegmentedChoices(
                options = tabs.indices.toList(),
                selected = selectedTab,
                // 与主界面拨钮同一枚珊瑚强调色：选中态 = 珊瑚色薄片，而不是另起一套墨黑
                selectedBg = palette.coral,
                selectedText = Color(0xFFFDFAF7),
                label = { tabs[it] },
                onSelect = { selectedTab = it }
            )

            Spacer(modifier = Modifier.height(14.dp))

            val contentTab = if (isRadio) when (selectedTab) {
                0 -> 20
                else -> 21
            } else selectedTab

            AnimatedContent(
                targetState = contentTab,
                transitionSpec = {
                    // 标签序号增大时新面板自右轻推入，回退时反向；幅度仅容器宽度 5%
                    val dir = if (targetState > initialState) 1 else -1
                    horizontalPanelTransform(dir)
                },
                label = "libraryTabPanel",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { tab ->
                Column(modifier = Modifier.fillMaxSize()) {
            when (tab) {
                20 -> {
                    LibraryHint("${radioStations.size} 档订阅 · 已存频点 ${radioStations.count { it.frequency > 0f }}")
                    RssAddEntry(label = "添加广播电台") { selectedTab = 1 }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(radioStations, key = { it.id }) { st ->
                            RadioSubscriptionRow(
                                station = st,
                                isActive = st.id == activeRadioId,
                                onClick = { radioDetailStation = st },
                                onUnsubscribe = { unsubscribeDialogStation = st }
                            )
                            HairlineDivider()
                        }
                    }
                }

                21 -> {
                    RadioDiscoverTab(
                        subscribedUrls = radioStations.map { it.streamUrl }.toSet(),
                        onSubscribe = onSubscribeRadio
                    )
                }

                0 -> {
                    AnimatedVisibility(
                        visible = lastRemoved != null,
                        enter = fadeIn(tween(180, easing = PocketMotion.Standard)) +
                            expandVertically(
                                animationSpec = tween(230, easing = PocketMotion.EmphasizedDecel),
                                expandFrom = Alignment.Top
                            ),
                        exit = fadeOut(tween(120, easing = PocketMotion.Standard)) +
                            shrinkVertically(
                                animationSpec = tween(180, easing = PocketMotion.Standard),
                                shrinkTowards = Alignment.Top
                            )
                    ) {
                        val removed = lastRemoved ?: lastUndoShown ?: return@AnimatedVisibility
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.trackBg)
                                .padding(start = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "已移除「${removed.episode.title}」",
                                color = palette.inkSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clearAndSetSemantics {
                                        contentDescription = "撤销移除"
                                        role = Role.Button
                                        onClick(label = "撤销移除") {
                                            onRestoreListening(removed.show, removed.episode, removed.positionSec)
                                            lastRemoved = null
                                            true
                                        }
                                    }
                                    .softClick(cornerRadius = 8.dp) {
                                        onRestoreListening(removed.show, removed.episode, removed.positionSec)
                                        lastRemoved = null
                                    }
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "撤销",
                                    color = palette.coral,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    if (listeningEntries.isEmpty()) {
                        LibraryHint("在听")
                        LibraryEmpty("暂无未听完的内容")
                    } else {
                        LibraryHint("在听 · ${listeningEntries.size} 集")
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(listeningEntries, key = { "lp_${it.episode.id}" }) { entry ->
                                ListeningListRow(
                                    entry = entry,
                                    isActive = entry.episode.id == activeEpisodeId,
                                    onPlay = {
                                        onPlayEpisode(entry.show, entry.episode)
                                        closeSheet()
                                    },
                                    onOpenNotes = { onOpenEpisodeNotes(entry.show, entry.episode) },
                                    onOpenShow = { onOpenShowDetail(entry.show) },
                                    onRemove = {
                                        lastRemoved = entry
                                        onRemoveListening(entry.show, entry.episode)
                                    }
                                )
                                HairlineDivider()
                            }
                        }
                    }
                }

                1 -> {
                    LibraryHint(if (updateEntries.isEmpty()) "最近更新" else "最近更新 · ${updateEntries.size} 集")
                    if (updateEntries.isEmpty()) {
                        LibraryEmpty("暂无更新")
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(updateEntries, key = { "up_${it.show.id}_${it.episode.id}" }) { entry ->
                                UpdateListRow(
                                    entry = entry,
                                    isActive = entry.episode.id == activeEpisodeId,
                                    onPlay = {
                                        onPlayEpisode(entry.show, entry.episode)
                                        closeSheet()
                                    },
                                    onOpenNotes = { onOpenEpisodeNotes(entry.show, entry.episode) },
                                    onOpenShow = { onOpenShowDetail(entry.show) }
                                )
                                HairlineDivider()
                            }
                        }
                    }
                }

                2 -> {
                    LibraryHint("${subscriptionShows.size} 档订阅")
                    RssAddEntry(onClick = {
                        rssFeedback = null
                        showAddRssDialog = true
                    })
                    if (rssFeedback != null) {
                        Text(
                            text = rssFeedback.orEmpty(),
                            color = palette.accentInk,
                            fontSize = 11.5.sp,
                            lineHeight = 15.5.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = subscriptionListState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        gridItems(subscriptionShows, key = { it.id }) { show ->
                            SubscriptionGridCell(
                                show = show,
                                isActive = show.id == activeShowId,
                                onClick = { onOpenShowDetail(show) },
                                onUnsubscribe = { unsubscribeDialogShow = show }
                            )
                        }
                    }
                }

                3 -> {
                    DiscoverTab(
                        allShows = allShows,
                        onSubscribe = onSubscribeDiscover,
                        onOpenManualRss = {
                            rssFeedback = null
                            showAddRssDialog = true
                        }
                    )
                }

                4 -> {
                    if (downloadEntries.isEmpty()) {
                        LibraryHint("下载")
                        LibraryEmpty("暂无下载")
                    } else {
                        val totalBytes = completedDownloads.sumOf { it.sizeBytes }
                        val failedCount = downloadEntries.count { it.state is DownloadState.Failed }
                        val hint = buildString {
                            if (completedDownloads.isNotEmpty()) {
                                append("已下载 ${completedDownloads.size} 集 · ${formatBytes(totalBytes)}")
                            }
                            if (activeDownloadCount > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("$activeDownloadCount 集进行中")
                            }
                            if (isEmpty() && failedCount > 0) append("下载失败 $failedCount 集")
                            if (isEmpty()) append("下载")
                        }
                        LibraryHint(hint)
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(downloadEntries, key = { "dl_${it.episode.id}" }) { entry ->
                                DownloadListRow(
                                    show = entry.show,
                                    episode = entry.episode,
                                    state = entry.state,
                                    isActive = entry.episode.id == activeEpisodeId,
                                    onPlay = {
                                        onPlayEpisode(entry.show, entry.episode)
                                        closeSheet()
                                    },
                                    onCancel = { onCancelDownload(entry.show, entry.episode) },
                                    onDelete = { onDeleteDownload(entry.show, entry.episode) },
                                    onRetry = { onDownloadEpisode(entry.show, entry.episode) }
                                )
                                HairlineDivider()
                            }
                        }
                    }
                }

                else -> {
                    if (bookmarks.isEmpty()) {
                        LibraryHint("时间书签")
                        LibraryEmpty("暂无时间书签")
                    } else {
                        LibraryHint("${bookmarks.size} 个书签")
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(bookmarks, key = { it.id }) { bm ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .softClick(cornerRadius = 10.dp) {
                                            onJumpBookmark(bm)
                                            closeSheet()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatTime(bm.positionSec),
                                        color = palette.accentInk,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 52.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${bm.showName} · ${bm.episodeTitle}",
                                            color = palette.inkPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (bm.note.isNotEmpty()) {
                                            Text(
                                                text = bm.note,
                                                color = palette.inkSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clearAndSetSemantics {
                                                contentDescription = "删除 ${formatTime(bm.positionSec)} 处的书签"
                                                role = Role.Button
                                                onClick(label = "删除书签") {
                                                    onDeleteBookmark(bm)
                                                    true
                                                }
                                            }
                                            .softClick(cornerRadius = 8.dp) { onDeleteBookmark(bm) }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "删除",
                                            color = palette.inkMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                HairlineDivider()
                            }
                        }
                    }
                }
            }
                }
            }
        }
    }

    if (showAddRssDialog) {
        RssAddDialog(
            onDismiss = { showAddRssDialog = false },
            onSubmit = onAddRssFeed,
            onSuccess = { result ->
                showAddRssDialog = false
                rssFeedback = "已订阅「${result.show.showName}」"
                selectedTab = 2
            }
        )
    }

    // 订阅宫格长按菜单「退订」：先用确认弹窗说明会清理频点、书签与进度，再执行退订
    unsubscribeDialogShow?.let { show ->
        UnsubscribeShowDialog(
            show = show,
            onConfirm = { onUnsubscribeShow(show) },
            onDismiss = { unsubscribeDialogShow = null }
        )
    }

    // 电台订阅长按菜单「退订」：同一套确认弹窗，说明会清除该电台占用的频点
    unsubscribeDialogStation?.let { station ->
        UnsubscribeRadioDialog(
            station = station,
            onConfirm = { onUnsubscribeRadio(station) },
            onDismiss = { unsubscribeDialogStation = null }
        )
    }

    // 调频订阅页：点击电台与播客订阅页一致，先看详情再决定播放/退订
    radioDetailStation?.let { station ->
        RadioDetailDialog(
            initial = station,
            alreadySubscribed = true,
            onPlay = {
                radioDetailStation = null
                onPlayRadio(station)
                closeSheet()
            },
            onDismiss = { radioDetailStation = null }
        )
    }
}

/** 更新页条目：一个已订阅节目 + 它的最新一集 + 相对发布时间换算出的年龄（分钟） */
internal data class UpdateEntry(
    val show: PodcastShow,
    val episode: PodcastEpisode,
    val ageMinutes: Long
)

/** 下载页条目：一集下载中的本地单集 + 当前状态 */
private data class DownloadEntry(
    val show: PodcastShow,
    val episode: PodcastEpisode,
    val state: DownloadState
)

/** 在听页条目：一集已开始但尚未听完的单集 + 已听位置与最近收听时间 */
internal data class ListeningEntry(
    val show: PodcastShow,
    val episode: PodcastEpisode,
    val positionSec: Int,
    val updatedAt: Long,
    val ageMinutes: Long
)

/** One-line context note under the tab strip, same voice across all four tabs. */
@Composable
internal fun LibraryHint(text: String) {
    val palette = LocalPocketPalette.current
    Text(
        text = text,
        color = palette.inkMuted,
        fontSize = 11.5.sp,
        lineHeight = 15.5.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun ColumnScope.LibraryEmpty(text: String) {
    val palette = LocalPocketPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = palette.inkMuted, fontSize = 13.sp)
    }
}

@Composable
internal fun LibraryPill(
    label: String,
    highlighted: Boolean,
    danger: Boolean = false,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val bg = when {
        danger && filled -> if (enabled) palette.coral else palette.coral.copy(alpha = 0.5f)
        danger -> palette.coral.copy(alpha = if (palette.isDark) 0.18f else 0.12f)
        filled -> if (enabled) palette.accentSoft else palette.accentSoft.copy(alpha = 0.5f)
        highlighted -> palette.accentInk.copy(alpha = 0.12f)
        else -> palette.badgeBg
    }
    val fg = when {
        danger && filled -> Color(0xFFFDFAF7).copy(alpha = if (enabled) 1f else 0.75f)
        danger -> palette.coral
        filled -> Color(0xFFFDFAF7).copy(alpha = if (enabled) 1f else 0.75f)
        highlighted -> palette.accentInk
        else -> palette.inkSecondary
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                if (enabled) {
                    onClick(label = label) {
                        onClick()
                        true
                    }
                }
            }
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}
