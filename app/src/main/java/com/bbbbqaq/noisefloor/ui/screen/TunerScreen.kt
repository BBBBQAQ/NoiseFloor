package com.bbbbqaq.noisefloor.ui.screen

import android.content.ComponentName
import android.os.Bundle
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bbbbqaq.noisefloor.data.AppGraph
import com.bbbbqaq.noisefloor.data.AppMode
import com.bbbbqaq.noisefloor.data.BandSlot
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.DialPolicy
import com.bbbbqaq.noisefloor.data.DialSlot
import com.bbbbqaq.noisefloor.data.FrequencyAllocator
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.LastPlaybackSession
import com.bbbbqaq.noisefloor.data.PlayerSettings
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.PresetCatalog
import com.bbbbqaq.noisefloor.data.TunerBand
import com.bbbbqaq.noisefloor.data.backup.BackupCodec
import com.bbbbqaq.noisefloor.data.backup.BackupDocument
import com.bbbbqaq.noisefloor.data.backup.BackupMerge
import com.bbbbqaq.noisefloor.data.backup.BackupSettings
import com.bbbbqaq.noisefloor.data.backup.ImportMode
import com.bbbbqaq.noisefloor.data.backup.ImportSummary
import com.bbbbqaq.noisefloor.data.download.isDownloadableUrl
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastCatalog
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastDirectory
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.RefreshResult
import com.bbbbqaq.noisefloor.data.rss.RssAddResult
import com.bbbbqaq.noisefloor.data.rss.FeedFetchSupport
import com.bbbbqaq.noisefloor.data.rss.RssFeedClient
import com.bbbbqaq.noisefloor.data.rss.RssSubscriptionMapper
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.data.radio.RadioStationCatalog
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.normalizeFeedUrl
import com.bbbbqaq.noisefloor.feedback.HapticFeedbackEngine
import com.bbbbqaq.noisefloor.feedback.SoundFeedbackEngine
import com.bbbbqaq.noisefloor.playback.AudioCache
import com.bbbbqaq.noisefloor.playback.DemoMediaItems
import com.bbbbqaq.noisefloor.playback.PlaybackCommands
import com.bbbbqaq.noisefloor.playback.PodcastPlaybackService
import com.bbbbqaq.noisefloor.playback.playbackErrorCopy
import com.bbbbqaq.noisefloor.ui.components.DualMicroKnobsRow
import com.bbbbqaq.noisefloor.ui.components.MatteGrainSurface
import com.bbbbqaq.noisefloor.ui.components.MicroGrilleStrip
import com.bbbbqaq.noisefloor.ui.components.ModeToggleSwitch
import com.bbbbqaq.noisefloor.ui.components.RadioControlRow
import com.bbbbqaq.noisefloor.ui.components.RadioDialWindow
import com.bbbbqaq.noisefloor.ui.components.TactileControlRow
import com.bbbbqaq.noisefloor.ui.sheets.FullScreenSidePanel
import com.bbbbqaq.noisefloor.ui.sheets.LibrarySheet
import com.bbbbqaq.noisefloor.ui.sheets.RadioDetailDialog
import com.bbbbqaq.noisefloor.ui.sheets.SettingsSheet
import com.bbbbqaq.noisefloor.ui.sheets.ShowDetailSheet
import com.bbbbqaq.noisefloor.ui.sheets.ShowNotesSheet
import com.bbbbqaq.noisefloor.ui.sheets.SidePanelEdge
import com.bbbbqaq.noisefloor.ui.sheets.importSummaryText
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TunerScreen(
    settings: PlayerSettings,
    onUpdateSettings: (PlayerSettings) -> Unit,
    haptics: HapticFeedbackEngine,
    sounds: SoundFeedbackEngine
) {
    val palette = LocalPocketPalette.current
    // 顶栏图标与标题统一用和播放控制键图标一致的墨色：浅色主题往暖灰收一档，
    // 深色主题保持主墨色，避免顶栏比控制区还黑、两块墨色打架。
    val headerInk = if (palette.isDark) palette.inkPrimary else lerp(palette.inkPrimary, palette.inkSecondary, 0.55f)
    val context = LocalContext.current
    val repository = remember { AppGraph.libraryRepository(context.applicationContext) }
    val sessionStore = remember { AppGraph.sessionStore(context.applicationContext) }
    val downloadManager = remember { AppGraph.downloadManager(context.applicationContext) }
    val scope = rememberCoroutineScope()

    var mediaController by remember { mutableStateOf<MediaController?>(null) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    val isPlayerBuffering = playbackState == Player.STATE_BUFFERING

    val shows = remember { mutableStateListOf<PodcastShow>() }
    val dialBindings = remember { mutableStateMapOf<String, Float>() }

    /** 首页双模式：播客订阅 / 调频FM无线广播 */
    var appMode by remember { mutableStateOf(AppMode.PODCAST) }
    val radioStations = remember { mutableStateListOf<RadioStation>() }
    var podcastFreqSnapshot by remember { mutableFloatStateOf(98.0f) }
    var radioFreqSnapshot by remember { mutableFloatStateOf(98.0f) }
    /** 模式切换统一进度：0 = 播客、1 = 调频 FM，所有随模式变化的内容都由它驱动，保证同步过渡 */
    val modeBlend by animateFloatAsState(
        targetValue = if (appMode == AppMode.RADIO) 1f else 0f,
        // 线性主进度：各分段的缓动由下面的 smoothStep01 逐层控制，时序可精确编排
        animationSpec = tween(durationMillis = 560, easing = LinearEasing),
        label = "modeBlend"
    )

    var currentFreq by remember { mutableFloatStateOf(94.6f) }
    var isPlaying by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableIntStateOf(1) }
    /** 播放器最近一次 STATE_ENDED 对应的单集 id 与事件序号（驱动播完标已听 / 续播下一集） */
    var endedEpisodeId by remember { mutableStateOf<String?>(null) }
    var endedEventSeq by remember { mutableIntStateOf(0) }
    var volumeLevel by remember { mutableFloatStateOf(0.72f) }
    var isMuted by remember { mutableStateOf(false) }

    var isWindowDragging by remember { mutableStateOf(false) }
    var isKnobDragging by remember { mutableStateOf(false) }

    var roamingShowId by remember { mutableStateOf<String?>(null) }
    /** true = 空白频段停留触发的 15–30s 偶遇切片（尚未锁定）；false = 正式漫游态 */
    var isRoamingSlice by remember { mutableStateOf(false) }
    var sliceElapsedSec by remember { mutableIntStateOf(0) }
    var sliceDurationSec by remember { mutableIntStateOf(20) }
    val activeEpisodeOverrides = remember { mutableStateMapOf<String, String>() }

    val episodePositions = remember { mutableStateMapOf<String, Int>() }
    /** 各单集最近一次进度落库时间（毫秒），供「在听」按最近收听排序 */
    val episodeUpdatedAt = remember { mutableStateMapOf<String, Long>() }
    val bookmarks = remember { mutableStateListOf<BookmarkItem>() }

    var showLibrarySheet by remember { mutableStateOf(false) }
    /** 打开资料库时是否直接落在「发现」页（空态引导按钮用） */
    var libraryOpenOnDiscover by remember { mutableStateOf(false) }
    var showDetailId by remember { mutableStateOf<String?>(null) }
    var showNotesSheet by remember { mutableStateOf(false) }
    /** 节目详情弹窗打开时绑定的节目 / 单集：打开后即使调频频点漂移也不再换成别的节目 */
    var notesTargetShowId by remember { mutableStateOf<String?>(null) }
    var notesTargetEpisodeId by remember { mutableStateOf<String?>(null) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var radioInfoStation by remember { mutableStateOf<RadioStation?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }
    /** 播客单集播放失败时的原因文案；非空时进度槽位置显示内联错误条（重试 / 下一集） */
    var playbackError by remember { mutableStateOf<String?>(null) }
    /** 始终指向最新设置，供长延时协程（睡眠定时）安全回写单项，不覆盖期间改动的其它设置 */
    val latestSettings by rememberUpdatedState(settings)

    /** 表盘锁定状态就绪：水合完成前不跑自动选台，避免用空列表把已有落位清掉 */
    var dialReady by remember { mutableStateOf(false) }
    /** 正在应用备份：期间暂停进度回写与暂停落盘，避免旧播放位置覆盖刚恢复的数据 */
    var restoringBackup by remember { mutableStateOf(false) }
    val restoringBackupState = rememberUpdatedState(restoringBackup)

    /** 把表盘落位的差异写回 Room：新入选 / 换位保存频点，掉出表盘的收回 */
    suspend fun persistDialDiff(previous: Map<String, Float>, next: Map<String, Float>) {
        previous.keys.filter { it !in next }.forEach { repository.removeBinding(it) }
        next.forEach { (id, freq) -> if (previous[id] != freq) repository.saveBinding(id, freq) }
    }

    // 播客库水合：空库不预置模拟节目，全部内容来自用户真实订阅；进度默认取单集初始位置，再用持久化记录覆盖。
    // 启动与「从备份恢复」共用：恢复后调用同一函数即可把界面状态整体对齐到数据库最新内容。
    suspend fun hydrateFromRepository() {
        val snapshot = runCatching { repository.loadOrSeed() }.getOrNull() ?: return
        val lastSession = runCatching { sessionStore.load() }.getOrNull()
        shows.clear()
        shows.addAll(snapshot.shows)
        dialBindings.clear()
        dialBindings.putAll(snapshot.bindings)
        bookmarks.clear()
        bookmarks.addAll(snapshot.bookmarks)
        radioStations.clear()
        radioStations.addAll(snapshot.radioStations)
        episodePositions.clear()
        episodeUpdatedAt.clear()
        episodeUpdatedAt.putAll(snapshot.progressUpdatedAt)
        shows.forEach { sh ->
            sh.episodes.forEach { ep -> episodePositions[ep.id] = ep.initialPositionSec }
        }
        snapshot.progress.forEach { (epId, pos) -> episodePositions[epId] = pos }
        // 下载记录校对与清理：先等下载管理器读回已完成记录，再清掉已不在库中的残留下载
        runCatching { downloadManager.ensureLoaded() }
        runCatching {
            downloadManager.pruneMissingEpisodes(shows.flatMap { it.episodes }.map { it.id }.toSet())
        }
        // 上次播放现场：节目与单集仍在库中时恢复到同一档、同一集与同一频点（作为当前锁定计入表盘）；
        // 找不到（已退订 / 数据被替换）则沿用旧的自动选台
        val restored = lastSession?.let { s ->
            shows.firstOrNull { sh -> sh.id == s.showId && sh.episodes.any { it.id == s.episodeId } }
                ?.let { show -> show to s }
        }
        // 只有原本就在表盘上的节目才作为「当前锁定」保住频点；长尾订阅仍走漫游起播，不因恢复而占表盘位
        val restoredBoundShow = restored?.first?.takeIf { snapshot.bindings.containsKey(it.id) }
        val placed = DialPolicy.plan(
            shows = shows,
            progress = episodePositions,
            progressUpdatedAt = episodeUpdatedAt,
            activeShowId = restoredBoundShow?.id,
            nowMillis = System.currentTimeMillis(),
            existingBindings = snapshot.bindings
        )
        dialBindings.clear()
        dialBindings.putAll(placed)
        persistDialDiff(snapshot.bindings, placed)
        if (restored != null) {
            val (restoredShow, session) = restored
            activeEpisodeOverrides[restoredShow.id] = session.episodeId
            val bound = dialBindings[restoredShow.id]
            if (bound != null) {
                roamingShowId = null
                isRoamingSlice = false
                sliceElapsedSec = 0
                currentFreq = bound
            } else {
                // 不在表盘上的长尾订阅（上次是漫游起播）：以漫游方式恢复，不强行塞回表盘
                roamingShowId = restoredShow.id
                isRoamingSlice = false
                sliceElapsedSec = 0
                currentFreq = session.frequency
                    .takeIf { it >= PresetCatalog.MIN_FREQ && it <= PresetCatalog.MAX_FREQ } ?: 98.0f
            }
            isPlaying = true
        } else {
            roamingShowId = null
            isRoamingSlice = false
            sliceElapsedSec = 0
            val startSlot = PresetCatalog.buildSlotsForBand(TunerBand.FM, shows, dialBindings).firstOrNull()
            currentFreq = startSlot?.frequency ?: 98.0f
            isPlaying = startSlot != null
        }
        dialReady = true
    }

    LaunchedEffect(Unit) { hydrateFromRepository() }

    // 任务 2：连接 Media3 后台播放服务；状态监听把锁屏/通知栏/耳机键/音频焦点的变化同步回 UI
    DisposableEffect(Unit) {
        val appContext = context.applicationContext
        val token = SessionToken(appContext, ComponentName(appContext, PodcastPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                // 重新加载成功：收起上一次失败留下的内联错误条
                if (state == Player.STATE_READY) playbackError = null
                // 自然播完：记录是哪一集结束（mediaId），由下方 LaunchedEffect 做收尾，避免在回调线程改业务状态
                if (state == Player.STATE_ENDED) {
                    val endedId = mediaController?.currentMediaItem?.mediaId
                    if (endedId != null) {
                        endedEpisodeId = endedId
                        endedEventSeq += 1
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                isPlaying = playWhenReady
            }

            override fun onPlayerError(error: PlaybackException) {
                // 电台直播流断链 / 格式不支持时 ExoPlayer 会停在错误态：不要让界面继续假装「直播中」
                playbackState = Player.STATE_IDLE
                if (appMode == AppMode.RADIO) {
                    isPlaying = false
                    toastText = "这台电台暂时播不了，换一台试试"
                } else {
                    // 播客单集：退出「播放中」假象，在进度槽位置给出原因 + 重试 / 下一集
                    isPlaying = false
                    playbackError = describePlaybackError(error)
                }
            }
        }
        future.addListener({
            runCatching { future.get() }.onSuccess { controller ->
                controller.addListener(listener)
                playbackState = controller.playbackState
                mediaController = controller
            }
        }, ContextCompat.getMainExecutor(appContext))
        onDispose {
            mediaController = null
            MediaController.releaseFuture(future)
        }
    }

    /**
     * 读数与界面各层用的两套频点：正在退出的那一面保留离开时的频点（快照），
     * 不从另一模式的 currentFreq 借数，避免切换过渡中锁台信息与读数瞬间闪变
     */
    val shownPodcastFreq = if (appMode == AppMode.PODCAST) currentFreq else podcastFreqSnapshot
    val shownRadioFreq = if (appMode == AppMode.RADIO) currentFreq else radioFreqSnapshot

    /** 播客模式只保留上表盘的频道：DialPolicy 选出的节目按固定频点铺在刻度上 */
    val bandSlots = remember(shows.toList(), dialBindings.toMap()) {
        PresetCatalog.buildSlotsForBand(TunerBand.FM, shows, dialBindings)
    }
    /** 邻台距离 d = |f - f_station|（MHz），驱动正片增益、底噪与锁频判定 */
    val nearestStationDistance = remember(bandSlots, shownPodcastFreq) {
        nearestSlotDistance(bandSlots, shownPodcastFreq)
    }
    val lockedSlot = remember(bandSlots, shownPodcastFreq) {
        PresetCatalog.findLockedSlot(bandSlots, shownPodcastFreq)
    }

    /** 调频FM广播：已订阅的真实电台按频点铺在刻度上 */
    val radioSlots = remember(radioStations.toList()) {
        radioStations.filter { it.frequency > 0f }.sortedBy { it.frequency }
    }
    val lockedRadio = remember(radioSlots, shownRadioFreq) {
        radioSlots.firstOrNull { abs(it.frequency - shownRadioFreq) <= PresetCatalog.LOCK_RADIUS }
    }
    /**
     * 播客模式刻度差异标识：每个节目取「最近收听且听到一半」的单集进度（0..1），
     * 刻度的台位圆点外会画一圈随进度填充的细弧；没有在听内容的台位为 0，保持原来的圆点样式。
     */
    val bandListenProgress: Map<String, Float> = remember(
        shows.toList(), episodePositions.toMap(), episodeUpdatedAt.toMap()
    ) {
        bandListenProgressFor(shows, episodePositions, episodeUpdatedAt)
    }
    val podcastDisplaySlots: List<BandSlot> = remember(bandSlots, bandListenProgress) {
        podcastDisplaySlotsFor(bandSlots, bandListenProgress)
    }
    val displaySlots: List<DialSlot> = if (appMode == AppMode.RADIO) radioSlots else podcastDisplaySlots
    val displayLocked: DialSlot? = if (appMode == AppMode.RADIO) lockedRadio else lockedSlot
    val displayNearestDistance = remember(displaySlots, currentFreq) {
        nearestSlotDistance(displaySlots, currentFreq)
    }
    /** 两种模式各自是否还没有内容：只影响各自面板的提示与按键可用性，不改变整页版式高度 */
    val podcastEmpty = shows.isEmpty()
    val radioEmpty = radioStations.isEmpty()
    /**
     * 统一过渡的派生量：全程零位移、零缩放，只做原位透明度过渡，版式主轴与控件位置完全静止，
     * 切换过程不存在任何上下或左右抖动。时序编排成自上而下依次「换面」的慢节奏（总时长 560ms，
     * 各层用五次 S 曲线，起止都几乎无感，不会有突然亮起或硬切）：
     *  - 旧内容整体淡出：0–40%（约 224ms 缓慢退净）
     *  - 上层（模式胶囊、表盘丝印、频率读数）：13%–71% 淡入（约 73–398ms，先换面、先亮新读数）
     *  - 信息区（单集 / 电台标题与读数）：21%–77% 淡入（约 118–431ms）
     *  - 控制区（进度槽 / 五键 / 三键）：29%–93% 淡入（约 162–520ms），最后落定
     * 交接处新旧两套内容透明度都不高（合计最低约 0.26），不会出现明显叠影或空白帧。
     */
    val p = modeBlend.coerceIn(0f, 1f)
    val modeQ = if (appMode == AppMode.RADIO) p else 1f - p
    val exitAll = smootherStep01(1f - modeQ / 0.40f)
    val topEnter = smootherStep01((modeQ - 0.13f) / 0.58f)
    val infoEnter = smootherStep01((modeQ - 0.21f) / 0.56f)
    val deckEnter = smootherStep01((modeQ - 0.29f) / 0.64f)
    val podTop = if (appMode == AppMode.PODCAST) topEnter else exitAll
    val radioTop = if (appMode == AppMode.RADIO) topEnter else exitAll
    val podInfo = if (appMode == AppMode.PODCAST) infoEnter else exitAll
    val radioInfo = if (appMode == AppMode.PODCAST) exitAll else infoEnter
    val podDeck = if (appMode == AppMode.PODCAST) deckEnter else exitAll
    val radioDeck = if (appMode == AppMode.PODCAST) exitAll else deckEnter

    val activeShow: PodcastShow? = remember(roamingShowId, lockedSlot, shows.toList()) {
        if (roamingShowId != null) shows.firstOrNull { it.id == roamingShowId }
        else lockedSlot?.show
    }
    val activeEpisode: PodcastEpisode? = remember(activeShow, activeEpisodeOverrides.toMap()) {
        resolveActiveEpisode(activeShow, activeShow?.id?.let { activeEpisodeOverrides[it] })
    }

    /** 记录上次播放现场（节目 / 单集 / 频点）：下次进入应用时恢复到同一位置 */
    fun persistSession() {
        if (!dialReady) return
        val show = activeShow ?: return
        val ep = activeEpisode ?: return
        val freq = if (roamingShowId != null) currentFreq else (dialBindings[show.id] ?: currentFreq)
        val stamp = System.currentTimeMillis()
        scope.launch {
            runCatching { sessionStore.save(LastPlaybackSession(show.id, ep.id, freq, stamp)) }
        }
    }

    // 切台 / 换集 / 水合完成即写入现场
    LaunchedEffect(dialReady, activeShow?.id, activeEpisode?.id) {
        if (dialReady) persistSession()
    }

    // 退到后台或划掉任务前：把当前进度与播放现场落盘，避免重新进入时丢失最后几秒与所在节目
    val persistOnStop = rememberUpdatedState {
        if (dialReady && !restoringBackupState.value) {
            persistSession()
            activeEpisode?.let { ep ->
                val pos = episodePositions[ep.id] ?: 0
                scope.launch { runCatching { repository.saveProgress(ep.id, pos) } }
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) persistOnStop.value()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // —— 表盘自动选台 ——
    /** 「正在听」的节目集合：进度落在 (0, 时长) 的单集所属节目；进度数值变化而集合不变时不触发重算 */
    val dialInProgressIds: Set<String> = remember(shows.toList(), episodePositions.toMap()) {
        shows.mapNotNull { sh ->
            DialPolicy.inProgressAt(sh, episodePositions, episodeUpdatedAt)?.let { sh.id }
        }.toSet()
    }
    var dialClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // 7 天窗口会随时间滚动：每分钟推进一次时钟，到期的节目自动下表盘
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            dialClock = System.currentTimeMillis()
        }
    }
    /**
     * 按 DialPolicy 同步表盘：最近一周有更新 / 正在听 / 当前锁定的节目自动上表盘，其余收回频点留在播客库。
     * 只有落位映射真的变化时才写回 Room。
     */
    fun syncDial(lockedShowId: String?, nowMillis: Long) {
        val next = DialPolicy.plan(
            shows = shows,
            progress = episodePositions,
            progressUpdatedAt = episodeUpdatedAt,
            activeShowId = lockedShowId,
            nowMillis = nowMillis,
            existingBindings = dialBindings
        )
        val prev = dialBindings.toMap()
        if (prev == next) return
        dialBindings.clear()
        dialBindings.putAll(next)
        scope.launch { persistDialDiff(prev, next) }
    }
    LaunchedEffect(dialReady, shows.toList(), dialInProgressIds, activeShow?.id, appMode, dialClock) {
        if (!dialReady || appMode != AppMode.PODCAST) return@LaunchedEffect
        // 漫游播放的节目不算「锁定」：不因为正在漫游就被塞回表盘
        syncDial(if (roamingShowId != null) null else activeShow?.id, dialClock)
    }

    /** 正片增益：锁频区 1.0；渗入区 smoothstep 0.35→1.0；空白区 0（仅底噪/偶遇切片） */
    val stationGain = stationGainFor(roamingShowId != null, displayNearestDistance)

    fun clearRoaming() {
        roamingShowId = null
        isRoamingSlice = false
        sliceElapsedSec = 0
    }

    fun lockRoamSlice() {
        if (!isRoamingSlice) return
        isRoamingSlice = false
        sliceElapsedSec = 0
        haptics.stationLock()
        sounds.playStationLock()
        toastText = "已锁定 ${activeShow?.showName.orEmpty()} · 漫游中"
    }

    /** 统一定位入口：同步 UI 进度与 Media3 播放位置（仅当播放器正载入该集时） */
    fun seekActiveTo(sec: Int) {
        val ep = activeEpisode ?: return
        val clamped = sec.coerceIn(0, ep.durationSec)
        episodePositions[ep.id] = clamped
        mediaController?.takeIf { it.currentMediaItem?.mediaId == ep.id }?.seekTo(clamped.toLong() * 1000L)
    }

    /**
     * 单集自然播完（Media3 STATE_ENDED）的统一收尾：
     *  1. 该集标已听、进度归零（「在听」随之移除，下次按播放从头重听）；
     *  2. 若播完的是最新一集，清除该节目的新更点；
     *  3. 顺位续播同节目下一集未听单集，没有下一集才停播。
     */
    fun handleEpisodeFinished(show: PodcastShow, ep: PodcastEpisode) {
        val idx = shows.indexOfFirst { it.id == show.id }
        if (idx < 0) return
        val current = shows[idx]
        val episodesAfter = current.episodes.map { if (it.id == ep.id) it.copy(isUnplayed = false) else it }
        val latestListened = episodesAfter.firstOrNull()?.isUnplayed == false
        val updated = current.copy(
            episodes = episodesAfter,
            hasNewUpdate = current.hasNewUpdate && !latestListened
        )
        shows[idx] = updated
        episodePositions[ep.id] = 0
        episodeUpdatedAt.remove(ep.id)
        scope.launch {
            repository.saveShow(updated)
            repository.saveProgress(ep.id, 0)
        }
        // 自然播完后顺位续播同节目下一集未听单集（在播列表里找当前集之后的下一集）
        if (appMode == AppMode.PODCAST && roamingShowId == null) {
            val nextEp = nextUnplayedEpisodeAfter(episodesAfter, ep.id)
            if (nextEp != null) {
                activeEpisodeOverrides[updated.id] = nextEp.id
                episodeUpdatedAt[nextEp.id] = System.currentTimeMillis()
                isPlaying = true
                toastText = "已听完《${ep.title}》· 续播下一集"
                return
            }
        }
        isPlaying = false
        toastText = "已听完《${ep.title}》· 已标记已听"
    }

    // 播完事件 → 收尾（仅当该集仍是当前节目正在播的单集时才生效，避免换台后误伤新节目）
    LaunchedEffect(endedEventSeq) {
        if (endedEventSeq == 0) return@LaunchedEffect
        val epId = endedEpisodeId ?: return@LaunchedEffect
        val show = activeShow ?: return@LaunchedEffect
        val ep = show.episodes.firstOrNull { it.id == epId } ?: return@LaunchedEffect
        handleEpisodeFinished(show, ep)
    }

    var lastLockedShowId by remember { mutableStateOf<String?>(null) }
    val currentLockKey = if (appMode == AppMode.RADIO) lockedRadio?.id else lockedSlot?.show?.id
    LaunchedEffect(currentLockKey, roamingShowId) {
        if (roamingShowId != null) return@LaunchedEffect
        val newId = currentLockKey
        if (newId != null && newId != lastLockedShowId) {
            lastLockedShowId = newId
            haptics.stationLock()
            sounds.playStationLock()
        } else if (newId == null) {
            lastLockedShowId = null
        }
    }

    // 邻台距离 d 驱动调频底噪：锁频区严格 0f，渗入区 smoothstep 0→0.14，空白区 0.14
    LaunchedEffect(
        displayNearestDistance, roamingShowId, settings.fmStaticEnabled, isPlaying, isMuted,
        volumeLevel, isPlayerBuffering, activeShow?.id, lockedRadio?.id, appMode
    ) {
        if (!settings.fmStaticEnabled || isMuted || !isPlaying) {
            sounds.updateStaticVolume(0f)
            return@LaunchedEffect
        }
        val hasSignal = appMode == AppMode.RADIO || activeShow != null
        // 网络缓冲期间允许垫极轻底噪；一旦 READY 出声立即回到严格的 0f
        val level = staticNoiseLevelFor(roamingShowId != null, isPlayerBuffering, hasSignal, displayNearestDistance)
        sounds.updateStaticVolume(level * volumeLevel)
    }

    // 空白频段停留 650ms：播放态 + 开启空频漫游时，偶遇一段 15–30s 切片
    LaunchedEffect(
        currentFreq, isWindowDragging, isKnobDragging, isPlaying, isMuted,
        settings.emptyBandRoamingEnabled, bandSlots, roamingShowId, appMode
    ) {
        if (appMode != AppMode.PODCAST) return@LaunchedEffect
        if (roamingShowId != null) return@LaunchedEffect
        if (!isPlaying || isMuted || !settings.emptyBandRoamingEnabled) return@LaunchedEffect
        if (isWindowDragging || isKnobDragging) return@LaunchedEffect
        if (nearestStationDistance <= PresetCatalog.BLEED_RADIUS) return@LaunchedEffect
        delay(650)
        val pool = shows.filter { sh -> dialBindings[sh.id] == null }
        val candidates = pool
            .flatMap { sh -> sh.episodes.map { ep -> sh to ep } }
            .filter { (sh, _) -> sh.id != activeShow?.id }
        val pick = candidates.randomOrNull() ?: return@LaunchedEffect
        val (pickShow, pickEp) = pick
        roamingShowId = pickShow.id
        isRoamingSlice = true
        sliceElapsedSec = 0
        sliceDurationSec = (15..30).random()
        activeEpisodeOverrides[pickShow.id] = pickEp.id
        episodePositions[pickEp.id] = (pickEp.chapters.randomOrNull()?.startSec ?: 0)
            .coerceIn(0, (pickEp.durationSec - 1).coerceAtLeast(0))
        haptics.ratchetTick(0.20f)
    }

    // 偶遇切片播完 15–30s 自动退回空白频段
    LaunchedEffect(isRoamingSlice, isPlaying, sliceDurationSec, roamingShowId) {
        if (!isRoamingSlice || !isPlaying) return@LaunchedEffect
        while (isRoamingSlice && sliceElapsedSec < sliceDurationSec) {
            delay(1000)
            sliceElapsedSec += 1
        }
        if (isRoamingSlice) {
            isRoamingSlice = false
            roamingShowId = null
            sliceElapsedSec = 0
        }
    }

    val currentSpeed = PresetCatalog.speeds[speedIndex]

    // —— Media3 真实播放管线（替代此前的协程模拟进度定时器）——
    LaunchedEffect(mediaController, isPlaying) {
        mediaController?.playWhenReady = isPlaying
    }

    // 正片音量绑定邻台增益：锁频 1.0、渗入区 0.35–1.0、空白区 0（静音），空频偶遇切片 1.0
    LaunchedEffect(mediaController, stationGain, volumeLevel, isMuted) {
        mediaController?.volume = if (isMuted) 0f else (stationGain * volumeLevel).coerceIn(0f, 1f)
    }

    // 倍速不变调：pitch 固定 1f，仅缩放 speed（0.8×–2.0×）
    LaunchedEffect(mediaController, currentSpeed, appMode) {
        if (appMode == AppMode.RADIO) return@LaunchedEffect
        mediaController?.setPlaybackParameters(PlaybackParameters(currentSpeed, 1f))
    }

    LaunchedEffect(mediaController, settings.skipSilenceEnabled) {
        mediaController?.sendCustomCommand(
            PlaybackCommands.SET_SKIP_SILENCE,
            Bundle().apply { putBoolean(PlaybackCommands.ARG_ENABLED, settings.skipSilenceEnabled) }
        )
    }

    LaunchedEffect(mediaController, settings.voiceBoostEnabled) {
        mediaController?.sendCustomCommand(
            PlaybackCommands.SET_VOICE_BOOST,
            Bundle().apply { putBoolean(PlaybackCommands.ARG_ENABLED, settings.voiceBoostEnabled) }
        )
    }

    // 睡眠定时：到点真正暂停播放并清空定时；中间改其它设置不会影响倒计时
    LaunchedEffect(settings.sleepTimerEndsAt) {
        val end = settings.sleepTimerEndsAt ?: return@LaunchedEffect
        val remaining = end - System.currentTimeMillis()
        if (remaining > 0) delay(remaining)
        val wasPlaying = isPlaying
        isPlaying = false
        onUpdateSettings(latestSettings.copy(sleepTimerMinutes = null, sleepTimerEndsAt = null))
        if (wasPlaying) {
            haptics.buttonTap()
            sounds.playButtonTap()
            toastText = "睡眠定时结束 · 已暂停"
        }
    }

    // 兼容旧版本残留：只有分钟数没有到点时间时视为无效定时并清掉
    LaunchedEffect(settings.sleepTimerMinutes, settings.sleepTimerEndsAt) {
        if (settings.sleepTimerMinutes != null && settings.sleepTimerEndsAt == null) {
            onUpdateSettings(latestSettings.copy(sleepTimerMinutes = null))
        }
    }

    // 按节目记忆倍速：切到某档节目时恢复它上次的倍速（关闭该开关则保持当前倍速）
    LaunchedEffect(activeShow?.id, settings.rememberSpeedPerShow) {
        if (!settings.rememberSpeedPerShow) return@LaunchedEffect
        val showId = activeShow?.id ?: return@LaunchedEffect
        speedIndex = (settings.speedByShow[showId] ?: 1).coerceIn(0, PresetCatalog.speeds.lastIndex)
    }

    // 换台 / 换单集 / 空频偶遇切片：切 MediaItem 并从各自保存的进度起播（仅播客模式）
    LaunchedEffect(mediaController, appMode, activeShow?.id, activeEpisode?.id) {
        if (appMode != AppMode.PODCAST) return@LaunchedEffect
        val c = mediaController ?: return@LaunchedEffect
        val show = activeShow ?: return@LaunchedEffect
        val ep = activeEpisode ?: return@LaunchedEffect
        // 切换到新单集（或重试后重新起播）：收起上一集可能残留的错误条
        playbackError = null
        val sameItem = c.currentMediaItem?.mediaId == ep.id
        val startMs = if (sameItem) {
            c.currentPosition.coerceAtLeast(0L)
        } else {
            ((episodePositions[ep.id] ?: ep.initialPositionSec).toLong() * 1000L).coerceAtLeast(0L)
        }
        c.setMediaItem(DemoMediaItems.forEpisode(show, ep, downloadManager.localFileFor(ep.id)), startMs)
        c.prepare()
        c.playWhenReady = isPlaying
    }

    // 调频FM无线广播：锁频即切换到真实在线广播流（直播流无进度、无倍速）
    LaunchedEffect(mediaController, appMode, lockedRadio?.id, lockedRadio?.streamUrl, isPlaying) {
        if (appMode != AppMode.RADIO) return@LaunchedEffect
        val c = mediaController ?: return@LaunchedEffect
        val station = lockedRadio
        if (station == null) {
            if (c.mediaItemCount > 0) {
                c.stop()
                c.clearMediaItems()
                c.prepare()
            }
            return@LaunchedEffect
        }
        if (c.currentMediaItem?.mediaId != station.id) {
            // 先掐断上一路（正在播的播客）：即便新电台流的 MediaItem 创建失败，也不会让播客继续出声
            c.stop()
            c.setMediaItem(
                MediaItem.Builder()
                    .setUri(station.streamUrl)
                    .setMediaId(station.id)
                    // 直播流无界：标记为 live 后走无缓存的 MediaSource，避免把播客缓存挤掉
                    .setCustomCacheKey(AudioCache.LIVE_CACHE_KEY_PREFIX + station.id)
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(station.name)
                                    .setArtist(station.localRegion())
                                    .apply {
                                        val art = station.favicon?.trim().orEmpty()
                                        if (art.startsWith("http://") || art.startsWith("https://")) {
                                            setArtworkUri(Uri.parse(art))
                                        }
                                    }
                                    .build()
                            )
                    .build()
            )
            c.setPlaybackParameters(PlaybackParameters(1f, 1f))
            c.prepare()
        }
        c.playWhenReady = isPlaying
    }

    // 真实进度回写：仅在播放项与当前单集一致时写回，避免空白频段/缓冲切换污染各集进度；
    // 每前进 >= 4 秒节流写入一次 Room（拖动进度条 / 连续调频不会引发写风暴）
    LaunchedEffect(mediaController, activeEpisode?.id, appMode) {
        if (appMode != AppMode.PODCAST) return@LaunchedEffect
        val c = mediaController ?: return@LaunchedEffect
        val epId = activeEpisode?.id ?: return@LaunchedEffect
        val epAudioUrl = activeEpisode?.audioUrl
        var lastKnownDur = activeEpisode?.durationSec ?: 0
        var lastSavedSec = episodePositions[epId] ?: 0
        while (true) {
            delay(250)
            // 应用备份恢复数据期间不回写：旧单集的进度会覆盖刚恢复的记录
            if (!restoringBackupState.value && c.currentMediaItem?.mediaId == epId && c.playbackState != Player.STATE_ENDED) {
                val posMs = c.currentPosition
                if (posMs >= 0L) {
                    val sec = (posMs / 1000L).toInt()
                    episodePositions[epId] = sec
                    if (abs(sec - lastSavedSec) >= 4) {
                        lastSavedSec = sec
                        episodeUpdatedAt[epId] = System.currentTimeMillis()
                        repository.saveProgress(epId, sec)
                    }
                }
                // RSS 源缺 itunes:duration 时订阅阶段只能用 20 分钟估算值；Media3 解析出真实总时长后回写一次
                val totalMs = c.duration
                if (epAudioUrl != null && totalMs != C.TIME_UNSET && totalMs > 1000L) {
                    val realSec = (totalMs / 1000L).toInt()
                    if (abs(realSec - lastKnownDur) > 5) {
                        lastKnownDur = realSec
                        val showIdx = shows.indexOfFirst { sh -> sh.episodes.any { it.id == epId } }
                        if (showIdx >= 0) {
                            val sh = shows[showIdx]
                            val updated = sh.copy(
                                episodes = sh.episodes.map {
                                    if (it.id == epId) it.copy(durationSec = realSec) else it
                                }
                            )
                            shows[showIdx] = updated
                            repository.saveShow(updated)
                        }
                    }
                }
            }
        }
    }

    // 暂停时立即落盘当前进度，避免杀进程丢失最后几秒
    LaunchedEffect(isPlaying, appMode) {
        if (appMode == AppMode.PODCAST && !isPlaying && !restoringBackupState.value) {
            activeEpisode?.let { ep ->
                episodePositions[ep.id]?.let { pos ->
                    episodeUpdatedAt[ep.id] = System.currentTimeMillis()
                    repository.saveProgress(ep.id, pos)
                }
            }
        }
    }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(1700)
            toastText = null
        }
    }

    fun switchAppMode(next: AppMode) {
        if (next == appMode) return
        clearRoaming()
        playbackError = null
        val wasPlaying = isPlaying
        if (next == AppMode.RADIO) {
            podcastFreqSnapshot = currentFreq
            appMode = AppMode.RADIO
            val slots = radioStations.filter { it.frequency > 0f }.sortedBy { it.frequency }
            val keep = slots.firstOrNull { abs(it.frequency - currentFreq) <= PresetCatalog.LOCK_RADIUS }
            // 回到上次听的电台；没有就就近，再没有就第一台
            val lastRadio = slots.firstOrNull { abs(it.frequency - radioFreqSnapshot) <= PresetCatalog.LOCK_RADIUS }
            currentFreq = keep?.frequency ?: lastRadio?.frequency ?: slots.firstOrNull()?.frequency ?: 98.0f
            isPlaying = wasPlaying && slots.isNotEmpty()
        } else {
            radioFreqSnapshot = currentFreq
            appMode = AppMode.PODCAST
            // 切回播客时回到原来的常听频点
            currentFreq = podcastFreqSnapshot
            isPlaying = wasPlaying && bandSlots.isNotEmpty()
        }
        haptics.stationLock()
        sounds.playBandSwitch()
    }

    fun nextRadioStation() {
        val slots = radioStations.filter { it.frequency > 0f }.sortedBy { it.frequency }
        if (slots.isEmpty()) return
        val idx = slots.indexOfFirst { abs(it.frequency - currentFreq) <= PresetCatalog.LOCK_RADIUS }
        val next = slots[(idx + 1) % slots.size]
        currentFreq = next.frequency
        isPlaying = true
        haptics.stationLock()
        sounds.playStationLock()
    }

    fun prevRadioStation() {
        val slots = radioStations.filter { it.frequency > 0f }.sortedBy { it.frequency }
        if (slots.isEmpty()) return
        val idx = slots.indexOfFirst { abs(it.frequency - currentFreq) <= PresetCatalog.LOCK_RADIUS }
        val prev = slots[if (idx < 0) 0 else (idx - 1 + slots.size) % slots.size]
        currentFreq = prev.frequency
        isPlaying = true
        haptics.stationLock()
        sounds.playStationLock()
    }

    /** 订阅一档真实广播电台：自动分配空余频点并立即锁频收听 */
    suspend fun subscribeRadioStation(station: RadioStation): String? {
        if (radioStations.any { it.streamUrl.equals(station.streamUrl, ignoreCase = true) }) {
            return "已订阅「${station.name}」"
        }
        val freq = if (station.frequency > 0f &&
            radioStations.none { abs(it.frequency - station.frequency) <= PresetCatalog.LOCK_RADIUS }
        ) station.frequency else RadioStationCatalog.allocateFrequency(radioStations)
        val ready = station.copy(frequency = freq)
        radioStations.add(ready)
        radioStations.sortBy { it.frequency }
        repository.addRadioStation(ready)
        if (appMode == AppMode.RADIO) {
            currentFreq = freq
            isPlaying = true
        }
        haptics.stationLock()
        sounds.playStationLock()
        toastText = "已订阅「${ready.name}」· ${formatFreq(freq)} MHz"
        return null
    }

    /** 退订广播电台：仅影响调频FM订阅，播客订阅不受影响 */
    suspend fun unsubscribeRadioStation(station: RadioStation): Boolean {
        if (radioStations.none { it.id == station.id }) return false
        val wasActive = lockedRadio?.id == station.id
        radioStations.removeAll { it.id == station.id }
        repository.removeRadioStation(station.id)
        if (wasActive) {
            val slots = radioStations.filter { it.frequency > 0f }.sortedBy { it.frequency }
            currentFreq = slots.firstOrNull()?.frequency ?: 98.0f
            isPlaying = slots.isNotEmpty()
        }
        haptics.buttonTap()
        sounds.playButtonTap()
        toastText = "已取消订阅「${station.name}」"
        return true
    }

    // 任务 3：RSS 订阅全流程 —— 抓取解析 → 订阅进列表顶部并写入 Room → 按表盘规则自动落位
    // 小宇宙等托管源对第三方关闭 RSS 时，用 Apple 播客目录数据替代（见 ApplePodcastCatalog）
    suspend fun addRssSubscription(
        rawUrl: String,
        artworkUrl: String = "",
        summary: String = "",
        appleIdHint: String? = null
    ): RssAddResult {
        var url = FeedFetchSupport.normalizeFeedInput(rawUrl)
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return RssAddResult.Failure("请输入以 http:// 或 https:// 开头的 RSS 地址")
        }
        // Apple 播客链接 / 发现页条目：记下节目 ID，RSS 读不到时改用 Apple 目录数据
        val linkAppleId = FeedFetchSupport.applePodcastIdFromLink(url)
        val appleId = linkAppleId ?: appleIdHint?.trim()?.takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } }
        if (linkAppleId != null) {
            // 贴的是 Apple Podcasts 节目网页链接：能取到 RSS 就优先用 RSS（内容最全），取不到再走目录数据
            ApplePodcastDirectory.resolveFeedUrl(linkAppleId).getOrNull()?.let { url = it }
        }
        // 去重：输入地址、对应的 Apple 目录地址任一已订阅都算重复
        val normalizedKeys = listOfNotNull(
            normalizeFeedUrl(url).takeIf { it.isNotEmpty() },
            appleId?.let { normalizeFeedUrl(ApplePodcastCatalog.lookupUrl(it)) }
        )
        shows.firstOrNull { s ->
            val key = normalizeFeedUrl(s.feedUrl)
            key.isNotEmpty() && normalizedKeys.any { it == key }
        }?.let { existing ->
            return RssAddResult.Failure("已订阅「${existing.showName}」")
        }
        val feed = RssFeedClient.fetch(url).getOrElse { err ->
            if (appleId != null) {
                ApplePodcastCatalog.fetchFeed(appleId).getOrElse { catalogErr ->
                    return RssAddResult.Failure(
                        catalogErr.message?.takeIf { it.isNotBlank() } ?: (err.message ?: "无法读取订阅源")
                    )
                }
            } else if (FeedFetchSupport.isXiaoyuzhouFeed(url)) {
                return RssAddResult.Failure(
                    "小宇宙已限制第三方客户端读取 RSS。请在「发现」页搜索节目名订阅，或粘贴该节目的 Apple Podcasts 链接"
                )
            } else {
                return RssAddResult.Failure(err.message?.takeIf { it.isNotBlank() } ?: "无法读取订阅源")
            }
        }
        // 抓取后按最终订阅身份再去重一次（小宇宙单集链接会归一到所属节目页地址）
        val finalKey = normalizeFeedUrl(feed.feedUrl)
        if (finalKey.isNotEmpty()) {
            shows.firstOrNull { normalizeFeedUrl(it.feedUrl) == finalKey }?.let { existing ->
                return RssAddResult.Failure("已订阅「${existing.showName}」")
            }
        }
        val mapped = RssSubscriptionMapper.toShow(feed)
        if (mapped.episodes.isEmpty()) {
            return RssAddResult.Failure("订阅源里没有可播放的音频单集")
        }
        val now = System.currentTimeMillis()
        val frequency = FrequencyAllocator.allocate(mapped, shows, dialBindings)
        val show = mapped.copy(
            artworkUrl = artworkUrl.takeIf { it.isNotBlank() } ?: mapped.artworkUrl,
            summary = summary.takeIf { it.isNotBlank() } ?: mapped.summary,
            addedAt = now
        )
        shows.add(0, show)
        dialBindings[show.id] = frequency
        repository.addShow(show)
        repository.saveBinding(show.id, frequency)
        // 订阅后立即起播：本周有新更的节目直接落到它的表盘频点；旧目录节目不上表盘，以漫游方式起播
        syncDial(lockedShowId = null, nowMillis = now)
        clearRoaming()
        val slot = dialBindings[show.id]
        if (slot != null) {
            currentFreq = slot
        } else {
            roamingShowId = show.id
        }
        isPlaying = true
        return RssAddResult.Success(show, frequency)
    }

    // 任务 3 补充：从 Apple Podcasts 推荐页订阅 —— 榜单条目先用 lookup 补全 RSS 地址与封面/简介，再走同一订阅管线；
    // 小宇宙托管源（feed.xyzfm.space）读不到时自动改用目录里的单集数据
    suspend fun subscribeFromDirectory(item: DiscoverPodcast): RssAddResult {
        val needsDetail = item.feedUrl == null || item.artworkUrl.isBlank() || item.summary.isBlank()
        val detailed = if (needsDetail) ApplePodcastDirectory.details(item.collectionId).getOrNull() else null
        val feedUrl = item.feedUrl ?: detailed?.feedUrl ?: ApplePodcastCatalog.lookupUrl(item.collectionId)
        return addRssSubscription(
            rawUrl = feedUrl,
            artworkUrl = item.artworkUrl.ifBlank { detailed?.artworkUrl.orEmpty() },
            summary = item.summary.ifBlank { detailed?.summary.orEmpty() },
            appleIdHint = item.collectionId
        )
    }

    // 订阅管理：取消订阅 —— 移除节目、单集、频点、进度与书签；若正在收听则切到本波段下一档
    suspend fun unsubscribeShow(show: PodcastShow): Boolean {
        val idx = shows.indexOfFirst { it.id == show.id }
        if (idx < 0) return false
        val wasActive = activeShow?.id == show.id
        shows.removeAt(idx)
        dialBindings.remove(show.id)
        bookmarks.removeAll { it.showId == show.id }
        show.episodes.forEach { ep -> episodePositions.remove(ep.id) }
        activeEpisodeOverrides.remove(show.id)
        downloadManager.deleteForShow(show.id)
        repository.removeShow(show.id)
        if (wasActive) {
            clearRoaming()
            val slots = PresetCatalog.buildSlotsForBand(TunerBand.FM, shows, dialBindings)
            currentFreq = slots.firstOrNull()?.frequency ?: 98.0f
            isPlaying = slots.isNotEmpty()
        }
        haptics.buttonTap()
        sounds.playButtonTap()
        toastText = "已取消订阅「${show.showName}」"
        return true
    }

    // 数据备份：把当前全部数据（含设置）编码为一份 JSON 文档，由设置页写入用户选择的位置
    suspend fun buildBackupDocument(): BackupDocument = BackupDocument(
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        appVersion = BackupCodec.APP_VERSION,
        createdAt = System.currentTimeMillis(),
        snapshot = repository.exportBackupSnapshot(),
        settings = BackupSettings.from(settings)
    )

    // 数据备份：按用户选择的「合并」或「替换」方式恢复，并把界面状态整体对齐到恢复后的数据库
    suspend fun applyBackupDocument(doc: BackupDocument, mode: ImportMode): ImportSummary {
        val before = repository.exportBackupSnapshot()
        val next = when (mode) {
            ImportMode.MERGE -> BackupMerge.merge(before, doc.snapshot)
            ImportMode.REPLACE -> BackupMerge.replace(doc.snapshot)
        }
        // 恢复期间先停住播放并暂停进度回写，避免旧单集的位置覆盖刚写入的数据
        restoringBackup = true
        isPlaying = false
        try {
            repository.applyBackupSnapshot(next)
            // 设置只随「替换」恢复（合并保留本机设置）；睡眠定时不随备份恢复
            val backupSettings = doc.settings
            val settingsApplied = mode == ImportMode.REPLACE && backupSettings != null
            if (mode == ImportMode.REPLACE && backupSettings != null) {
                onUpdateSettings(backupSettings.toPlayerSettings())
            }
            clearRoaming()
            activeEpisodeOverrides.clear()
            playbackError = null
            hydrateFromRepository()
            // 恢复的是同一档节目同一集时播放项不会自行重设：手动对齐到恢复后的位置
            val restoredEpisode = activeEpisode
            if (restoredEpisode != null) {
                val controller = mediaController
                if (controller != null && controller.currentMediaItem?.mediaId == restoredEpisode.id) {
                    controller.seekTo((episodePositions[restoredEpisode.id] ?: 0).toLong() * 1000L)
                }
            }
            val summary = BackupMerge.summarize(before, next, mode, settingsApplied)
            toastText = importSummaryText(summary)
            return summary
        } finally {
            restoringBackup = false
        }
    }

    // 订阅管理：刷新 RSS 订阅源 —— 重新抓取合并单集，保留已有单集的已听状态与节目频点设置
    suspend fun refreshSubscription(show: PodcastShow): RefreshResult {
        val feedUrl = show.feedUrl ?: return RefreshResult.Failure("内置节目无需刷新")
        val idx = shows.indexOfFirst { it.id == show.id }
        if (idx < 0) return RefreshResult.Failure("该订阅已不存在")
        val feed = RssFeedClient.fetch(feedUrl).getOrElse { err ->
            // 早期通过小宇宙 feed.xyzfm.space 订阅的节目：该域名已被小宇宙关闭第三方访问，
            // 用节目名在 Apple 播客目录里找回同一节目继续刷新（沿用原订阅地址，单集与收听状态不变）
            if (FeedFetchSupport.isXiaoyuzhouFeed(feedUrl)) {
                ApplePodcastCatalog.fetchFeedByName(show.showName, feedUrl).getOrElse {
                    return RefreshResult.Failure(err.message?.takeIf { it.isNotBlank() } ?: "无法读取订阅源")
                }
            } else {
                return RefreshResult.Failure(err.message?.takeIf { it.isNotBlank() } ?: "无法读取订阅源")
            }
        }
        val mapped = RssSubscriptionMapper.toShow(feed)
        if (mapped.episodes.isEmpty()) return RefreshResult.Failure("订阅源里没有可播放的音频单集")
        val current = shows[idx]
        val existingById = current.episodes.associateBy { it.id }
        val existingByAudio = current.episodes
            .filter { !it.audioUrl.isNullOrBlank() }
            .associateBy { it.audioUrl!! }
        // 以新抓取到的顺序为准（最新在前）：已有单集保留已听状态与期号，但标题/时长/简介/音频地址等元数据随源更新。
        // 单集 id 对不上时（如旧小宇宙订阅改用目录数据，guid 规则不同）按音频地址认回旧单集，保留原 id 与进度
        val merged = mapped.episodes.map { fresh ->
            val old = existingById[fresh.id] ?: fresh.audioUrl?.let { existingByAudio[it] }
            if (old == null) fresh else old.copy(
                episodeLabel = fresh.episodeLabel.ifBlank { old.episodeLabel },
                title = fresh.title.ifBlank { old.title },
                durationSec = if (fresh.durationSec > 0 &&
                    !(fresh.durationSec == RssSubscriptionMapper.ESTIMATED_DURATION_SEC && old.durationSec != fresh.durationSec)
                ) fresh.durationSec else old.durationSec,
                initialPositionSec = old.initialPositionSec,
                publishedLabel = fresh.publishedLabel.ifBlank { old.publishedLabel },
                summary = fresh.summary.ifBlank { old.summary },
                showNotes = fresh.showNotes.ifBlank { old.showNotes },
                chapters = if (fresh.chapters.isNotEmpty()) fresh.chapters else old.chapters,
                audioUrl = fresh.audioUrl ?: old.audioUrl,
                artworkUrl = fresh.artworkUrl ?: old.artworkUrl,
                // 发布时间随源更新，首次收录时间保留旧值（它决定这集算不算订阅后的新单集）
                publishedAt = fresh.publishedAt ?: old.publishedAt
            )
        }
            .distinctBy { it.id }
        val added = merged.count { existingById[it.id] == null }
        val updated = current.copy(
            episodes = merged,
            host = mapped.host.takeIf { it.isNotBlank() && it != "RSS 订阅" } ?: current.host,
            hasNewUpdate = current.hasNewUpdate || added > 0,
            artworkUrl = mapped.artworkUrl ?: current.artworkUrl,
            summary = mapped.summary.ifBlank { current.summary }
        )
        shows[idx] = updated
        merged.forEach { ep ->
            if (episodePositions[ep.id] == null) episodePositions[ep.id] = ep.initialPositionSec
        }
        repository.replaceShow(updated)
        return if (added > 0) RefreshResult.Updated(added, merged.size) else RefreshResult.UpToDate(merged.size)
    }

    // 指定单集起播：在表盘上的节目切回它的频点，没上表盘的以漫游方式起播
    fun playEpisodeInTuner(show: PodcastShow, ep: PodcastEpisode) {
        activeEpisodeOverrides[show.id] = ep.id
        episodeUpdatedAt[ep.id] = System.currentTimeMillis()
        val boundFreq = dialBindings[show.id]
        clearRoaming()
        if (boundFreq != null) {
            currentFreq = boundFreq
        } else {
            roamingShowId = show.id
        }
        isPlaying = true
    }

    /** 单集离线下载：只有真实网络音频直链可下载；内置合成音源直接提示 */
    fun startEpisodeDownload(show: PodcastShow, ep: PodcastEpisode) {
        if (!isDownloadableUrl(ep.audioUrl)) {
            toastText = "该单集没有可下载的音频"
            return
        }
        downloadManager.enqueue(show.id, ep)
        toastText = "已开始下载「${ep.title}」"
    }

    fun cancelEpisodeDownload(ep: PodcastEpisode) {
        downloadManager.cancel(ep.id)
        toastText = "已取消下载"
    }

    fun deleteEpisodeDownload(ep: PodcastEpisode) {
        downloadManager.delete(ep.id)
        toastText = "已删除下载"
    }

    /**
     * 出错后的「重试」：错误态下播放器处于 IDLE，仅置 playWhenReady 不会重新加载，需 prepare() 重新拉流；
     * 已缓存的内容会直接命中磁盘缓存起播。
     */
    fun retryActiveEpisode() {
        val ep = activeEpisode ?: return
        val c = mediaController ?: return
        if (c.currentMediaItem?.mediaId != ep.id) return
        playbackError = null
        c.prepare()
        isPlaying = true
    }

    /** 出错后的「下一集」：顺位切到同节目下一集（没有下一集时返回 false，UI 据此隐藏按钮） */
    fun playNextEpisodeAfterError(): Boolean {
        val show = activeShow ?: return false
        val next = nextEpisodeAfter(show.episodes, activeEpisode?.id) ?: return false
        playbackError = null
        activeEpisodeOverrides[show.id] = next.id
        episodeUpdatedAt[next.id] = System.currentTimeMillis()
        isPlaying = true
        return true
    }

    val activePositionSec = activeEpisode?.let { episodePositions[it.id] ?: 0 } ?: 0
    val activeDurationSec = activeEpisode?.durationSec ?: 1
    val progressRatio = if (activeEpisode != null) {
        (activePositionSec.toFloat() / activeDurationSec.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val epBookmarks = remember(activeEpisode?.id, bookmarks.toList()) {
        val epId = activeEpisode?.id ?: return@remember emptyList()
        bookmarks.filter { it.episodeId == epId }
    }
    val bookmarkRatios = remember(epBookmarks, activeDurationSec) {
        bookmarkRatiosFor(epBookmarks, activeDurationSec)
    }
    val isBookmarkedNearby = activeEpisode != null && hasBookmarkNearby(epBookmarks, activePositionSec)

    val leftKnobNormalized = when (settings.leftKnobRole) {
        LeftKnobRole.VOLUME -> if (isMuted) 0f else volumeLevel
        LeftKnobRole.SLEEP_TIMER -> ((settings.sleepTimerMinutes ?: 0) / 60f).coerceIn(0f, 1f)
        LeftKnobRole.SCRUB -> progressRatio
    }

    // 根容器：主界面之上叠放左右两块全屏侧滑菜单，滑入/退场动画由 FullScreenSidePanel 统一驱动
    Box(modifier = Modifier.fillMaxSize()) {
    MatteGrainSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TunerHeaderBar(
                headerInk = headerInk,
                onOpenLibrary = {
                    haptics.buttonTap()
                    sounds.playButtonTap()
                    libraryOpenOnDiscover = false
                    showLibrarySheet = true
                },
                onOpenSettings = {
                    haptics.buttonTap()
                    sounds.playButtonTap()
                    showSettingsSheet = true
                }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 2. 首页拨钮：仿实体滑动开关——播客（左）/ 调频 FM（右）
            ModeToggleSwitch(
                modeProgress = p,
                label = if (appMode == AppMode.RADIO) "当前模式：调频 FM，点按切换到播客" else "当前模式：播客，点按切换到调频 FM",
                onClick = {
                    if (appMode == AppMode.RADIO) {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        switchAppMode(AppMode.PODCAST)
                    } else {
                        haptics.stationLock()
                        sounds.playBandSwitch()
                        switchAppMode(AppMode.RADIO)
                    }
                }
            )

            Spacer(modifier = Modifier.weight(0.68f))

            // 3. Photorealistic recessed optical glass FM dial window
            RadioDialWindow(
                band = TunerBand.FM,
                frequency = currentFreq,
                podcastFace = appMode == AppMode.PODCAST,
                podcastFaceAlpha = podTop,
                radioFaceAlpha = radioTop,
                slots = displaySlots,
                lockedSlot = displayLocked,
                outgoingSlots = if (appMode == AppMode.RADIO) podcastDisplaySlots else radioSlots,
                outgoingLockedSlot = if (appMode == AppMode.RADIO) lockedSlot else lockedRadio,
                isRoaming = roamingShowId != null,
                isPlaying = isPlaying,
                isExternalKnobDragging = isKnobDragging,
                onFrequencyChange = { f ->
                    if (roamingShowId != null) clearRoaming()
                    currentFreq = f
                },
                onDraggingChange = { dragging -> isWindowDragging = dragging },
                onRatchetStep = {
                    haptics.ratchetTick()
                    sounds.playRatchetTick()
                },
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            Spacer(modifier = Modifier.weight(0.72f))

            // 4. Sculpted letterpress frequency readout + glowing mini LED jewel dot
            TunerFrequencyReadout(
                appMode = appMode,
                podcastFrequency = shownPodcastFreq,
                radioFrequency = shownRadioFreq,
                podcastAlpha = podTop,
                radioAlpha = radioTop,
                isRoaming = roamingShowId != null,
                isLocked = displayLocked != null,
                isPlayerBuffering = isPlayerBuffering,
                isPlaying = isPlaying,
                hasActiveShow = activeShow != null
            )

            Spacer(modifier = Modifier.weight(0.55f))

            // 5. Symmetrical dual micro knobs row (baked ceramic + CNC brushed aluminum)
            val lastKnobTick = remember { intArrayOf(0) }
            DualMicroKnobsRow(
                leftKnobRole = settings.leftKnobRole,
                leftValueNormalized = leftKnobNormalized,
                frequency = currentFreq,
                isMuted = isMuted,
                onLeftTap = {
                    haptics.buttonTap()
                    sounds.playButtonTap()
                    when (settings.leftKnobRole) {
                        LeftKnobRole.VOLUME -> {
                            isMuted = !isMuted
                            toastText = if (isMuted) "已静音" else "音量 ${(volumeLevel * 100).roundToInt()}%"
                        }
                        LeftKnobRole.SLEEP_TIMER -> {
                            val opts = PresetCatalog.sleepOptions
                            val idx = opts.indexOf(settings.sleepTimerMinutes)
                            val next = opts[(idx + 1) % opts.size]
                            onUpdateSettings(
                                settings.copy(
                                    sleepTimerMinutes = next,
                                    sleepTimerEndsAt = next?.let { System.currentTimeMillis() + it * 60_000L }
                                )
                            )
                            toastText = if (next == null) "睡眠定时已关闭" else "睡眠定时 ${next} 分钟"
                        }
                        LeftKnobRole.SCRUB -> if (appMode == AppMode.PODCAST) toastText = "拖动旋钮微调播放进度"
                    }
                },
                onLeftDragDelta = { delta ->
                    when (settings.leftKnobRole) {
                        LeftKnobRole.VOLUME -> {
                            isMuted = false
                            volumeLevel = (volumeLevel + delta).coerceIn(0f, 1f)
                            val step = (volumeLevel * 20).roundToInt()
                            if (step != lastKnobTick[0]) {
                                lastKnobTick[0] = step
                                haptics.ratchetTick(0.24f)
                            }
                            toastText = "音量 ${(volumeLevel * 100).roundToInt()}%"
                        }
                        LeftKnobRole.SLEEP_TIMER -> {
                            val nextMins = ((settings.sleepTimerMinutes ?: 0) + (delta * 60f)).roundToInt().coerceIn(0, 60)
                            val snapped = (nextMins / 15) * 15
                            if (snapped != (settings.sleepTimerMinutes ?: 0)) {
                                haptics.ratchetTick(0.32f)
                                sounds.playRatchetTick()
                                onUpdateSettings(
                                    settings.copy(
                                        sleepTimerMinutes = if (snapped == 0) null else snapped,
                                        sleepTimerEndsAt = if (snapped == 0) null else System.currentTimeMillis() + snapped * 60_000L
                                    )
                                )
                                toastText = if (snapped == 0) "睡眠定时已关闭" else "睡眠定时 ${snapped} 分钟"
                            }
                        }
                        LeftKnobRole.SCRUB -> {
                            if (appMode == AppMode.PODCAST) {
                                activeEpisode?.let { ep ->
                                    val prev = episodePositions[ep.id] ?: 0
                                    seekActiveTo(prev + (delta * 90f).roundToInt())
                                }
                            }
                        }
                    }
                },
                onRightDragFreqDelta = { df ->
                    if (roamingShowId != null) clearRoaming()
                    val prevTick = ((currentFreq - PresetCatalog.MIN_FREQ) / PresetCatalog.STEP_FREQ).roundToInt()
                    val next = (currentFreq + df).coerceIn(PresetCatalog.MIN_FREQ, PresetCatalog.MAX_FREQ)
                    currentFreq = next
                    val nextTick = ((next - PresetCatalog.MIN_FREQ) / PresetCatalog.STEP_FREQ).roundToInt()
                    if (nextTick != prevTick) {
                        haptics.ratchetTick(0.32f)
                        sounds.playRatchetTick()
                    }
                },
                onRightDragStateChange = { dragging ->
                    isKnobDragging = dragging
                    if (!dragging) {
                        snapTargetFrequency(displaySlots, currentFreq)?.let { currentFreq = it }
                    }
                },
                onRightLongPressRoam = {
                    if (appMode == AppMode.RADIO) {
                        nextRadioStation()
                    } else {
                        val unpinned = shows.filter { sh ->
                            dialBindings[sh.id] == null && sh.id != activeShow?.id
                        }
                        val pool = unpinned.ifEmpty { shows.filter { it.id != activeShow?.id } }
                        val pick = pool.randomOrNull()
                        if (pick != null) {
                            roamingShowId = pick.id
                            isRoamingSlice = false
                            isPlaying = true
                            haptics.stationLock()
                            sounds.playBandSwitch()
                            toastText = "漫游至：${pick.showName}"
                        }
                    }
                },
                modifier = Modifier.padding(horizontal = 28.dp)
            )

            Spacer(modifier = Modifier.weight(0.50f))

            // 6. 单集 / 电台信息区：固定 96dp，播客与调频两层按同一进度交叉淡化，切换时版式高度不变
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp),
                contentAlignment = Alignment.Center
            ) {
                // —— 播客层 ——
                ModeBlendLayer(
                    alpha = podInfo,
                    interactive = appMode == AppMode.PODCAST,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (podcastEmpty) {
                        CompactEmptyDeck(
                            title = "还没有订阅节目",
                            subtitle = "从播客目录里挑一个订阅",
                            onDiscover = {
                                haptics.buttonTap()
                                sounds.playButtonTap()
                                libraryOpenOnDiscover = true
                                showLibrarySheet = true
                            }
                        )
                    } else {
                        val isDialTuning = isKnobDragging || isWindowDragging
                        val blankWhileTuning = isDialTuning && activeEpisode == null
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = activeShow != null && activeEpisode != null) {
                                    haptics.buttonTap()
                                    sounds.playButtonTap()
                                    if (isRoamingSlice) {
                                        lockRoamSlice()
                                    } else {
                                        // 绑定打开瞬间的节目与单集，避免之后（如解绑频点触发空频漫游）弹窗内容跳成别的节目
                                        notesTargetShowId = activeShow?.id
                                        notesTargetEpisodeId = activeEpisode?.id
                                        showNotesSheet = true
                                    }
                                }
                                .padding(horizontal = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (blankWhileTuning) {
                                    " "
                                } else when {
                                    isRoamingSlice && activeShow != null -> "偶遇片段 · 点击锁定"
                                    activeShow != null && activeEpisode != null ->
                                        "${activeShow.showName} · ${activeEpisode.episodeLabel}"
                                    else -> "空频道"
                                },
                                color = if (isRoamingSlice) palette.coral else palette.inkMuted,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (blankWhileTuning) {
                                    "选节目中…"
                                } else {
                                    activeEpisode?.title ?: if (bandSlots.isEmpty()) {
                                        "表盘上暂时没有节目"
                                    } else {
                                        "左右拨动选节目"
                                    }
                                },
                                color = when {
                                    blankWhileTuning -> palette.inkSecondary
                                    activeEpisode != null -> palette.inkPrimary
                                    else -> palette.inkSecondary
                                },
                                style = TextStyle(
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.sp,
                                    shadow = Shadow(color = palette.letterpressShadow, offset = Offset(0f, 1f), blurRadius = 0.5f)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            Text(
                                text = if (blankWhileTuning) {
                                    " "
                                } else if (activeEpisode != null) {
                                    if (isRoamingSlice) {
                                        "偶遇 ${formatTime(activePositionSec)} / ${formatTime(sliceDurationSec)}"
                                    } else {
                                        "${formatTime(activePositionSec)} / ${formatTime(activeDurationSec)}"
                                    }
                                } else if (bandSlots.isEmpty()) {
                                    "从播客库挑选，或按播放漫游"
                                } else {
                                    " "
                                },
                                color = palette.inkMuted,
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum", letterSpacing = 0.6.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // —— 调频 FM 层 ——
                ModeBlendLayer(
                    alpha = radioInfo,
                    interactive = appMode == AppMode.RADIO,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (radioEmpty) {
                        CompactEmptyDeck(
                            title = "还没有订阅电台",
                            subtitle = "从国内电台目录里挑一个",
                            onDiscover = {
                                haptics.buttonTap()
                                sounds.playButtonTap()
                                libraryOpenOnDiscover = true
                                showLibrarySheet = true
                            }
                        )
                    } else {
                        val isDialTuning = isKnobDragging || isWindowDragging
                        val blankWhileTuning = isDialTuning && lockedRadio == null
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = lockedRadio != null) {
                                    haptics.buttonTap()
                                    sounds.playButtonTap()
                                    // 与播客点台标看详情一致：点电台锁频信息打开电台详情弹窗
                                    radioInfoStation = lockedRadio
                                }
                                .padding(horizontal = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = if (blankWhileTuning) {
                                    " "
                                } else {
                                    lockedRadio?.localRegion()?.ifBlank { "调频广播" } ?: "调频广播"
                                },
                                color = palette.inkMuted,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (blankWhileTuning) {
                                    "调谐中…"
                                } else {
                                    lockedRadio?.name ?: if (radioSlots.isEmpty()) "暂无电台" else "空白频段"
                                },
                                color = if (blankWhileTuning) palette.inkSecondary else palette.inkPrimary,
                                style = TextStyle(
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.sp,
                                    shadow = Shadow(color = palette.letterpressShadow, offset = Offset(0f, 1f), blurRadius = 0.5f)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            Text(
                                text = if (blankWhileTuning) {
                                    " "
                                } else {
                                    when {
                                        lockedRadio != null -> lockedRadio.tags.ifBlank { "实时直播" }
                                        radioSlots.isEmpty() -> "去「发现」添加电台"
                                        else -> "左右拨动寻找电台"
                                    }
                                },
                                color = palette.inkMuted,
                                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum", letterSpacing = 0.6.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 7/8. 控制区：播客（进度槽 + 五键）与调频（直播指示条 + 三键）两层等高叠放，
            //      由统一进度交叉淡化；空态也占位同高，切换时整页版式不上下跳动
            Box(modifier = Modifier.fillMaxWidth()) {
                ModeBlendLayer(
                    alpha = podDeck,
                    interactive = appMode == AppMode.PODCAST,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                // 出错时「下一集」只在同节目还有后续单集时出现
                val hasNextEpisode = activeShow?.let { hasFollowingEpisode(it.episodes, activeEpisode?.id) } == true
                // 7. Carved recessed progress groove + sculpted coral bead thumb（空态不显示空进度槽）
                //    出错时同一高度换成内联错误条：原因 + 重试 / 下一集，不挤压下方拨盘
                if (!podcastEmpty) {
                    TunerProgressSlot(
                        progressError = playbackError,
                        progressRatio = progressRatio,
                        bookmarkRatios = bookmarkRatios,
                        hasNextEpisode = hasNextEpisode,
                        onSeekRatio = { ratio ->
                            activeEpisode?.let { ep -> seekActiveTo((ratio * ep.durationSec).toInt()) }
                        },
                        onSeekFinished = {
                            haptics.ratchetTick()
                            sounds.playRatchetTick()
                        },
                        onRetry = { retryActiveEpisode() },
                        onNextEpisode = { playNextEpisodeAfterError() }
                    )
                } else {
                    // 空态也占住同高的 30dp 槽位，保证两层控制区等高、切换时整页不上下跳
                    Spacer(modifier = Modifier.height(30.dp))
                }

                Spacer(modifier = Modifier.height(22.dp))

                // 8. Symmetric 5-key baked porcelain + coral dish tactile deck
                TactileControlRow(
                    enabled = !podcastEmpty,
                    isPlaying = isPlaying,
                    isBookmarkedNearby = isBookmarkedNearby,
                    speed = currentSpeed,
                    onBookmarkClick = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        if (isRoamingSlice) lockRoamSlice()
                        val sh = activeShow ?: return@TactileControlRow
                        val ep = activeEpisode ?: return@TactileControlRow
                        if (isBookmarkedNearby) {
                            val removed = bookmarks.filter {
                                it.episodeId == ep.id && abs(it.positionSec - activePositionSec) <= 3
                            }
                            bookmarks.removeAll(removed)
                            scope.launch { removed.forEach { repository.deleteBookmark(it.id) } }
                            toastText = "已移除该处书签"
                        } else {
                            val bookmark = BookmarkItem(
                                showId = sh.id,
                                episodeId = ep.id,
                                stationFrequency = if (roamingShowId == null) lockedSlot?.frequency else null,
                                showName = sh.showName,
                                episodeTitle = ep.title,
                                positionSec = activePositionSec,
                                note = "标记于 ${formatTime(activePositionSec)}"
                            )
                            bookmarks.add(0, bookmark)
                            scope.launch { repository.saveBookmark(bookmark) }
                            toastText = "已添加书签 ${formatTime(activePositionSec)}"
                        }
                    },
                    onSeekBack = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        activeEpisode?.let { ep ->
                            seekActiveTo(((episodePositions[ep.id] ?: 0) - 15).coerceAtLeast(0))
                        }
                    },
                    onPlayPause = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        if (playbackError != null) {
                            // 出错后按播放键 = 重试当前集（错误态需 prepare() 才会重新加载）
                            if (isRoamingSlice) lockRoamSlice()
                            retryActiveEpisode()
                        } else if (isRoamingSlice) {
                            lockRoamSlice()
                        } else {
                            // 播完后按播放键：从 0 重听本集（Media3 在 ENDED 态仅置 playWhenReady 不会自动归零）
                            if (!isPlaying && playbackState == Player.STATE_ENDED) {
                                activeEpisode?.let { ep ->
                                    episodePositions[ep.id] = 0
                                    mediaController?.seekTo(0L)
                                }
                            }
                            isPlaying = !isPlaying
                        }
                    },
                    onSeekForward = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        activeEpisode?.let { ep ->
                            seekActiveTo(((episodePositions[ep.id] ?: 0) + 30).coerceAtMost(ep.durationSec))
                        }
                    },
                    onCycleSpeed = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        val next = (speedIndex + 1) % PresetCatalog.speeds.size
                        speedIndex = next
                        if (settings.rememberSpeedPerShow) {
                            activeShow?.let { sh ->
                                onUpdateSettings(
                                    latestSettings.copy(speedByShow = latestSettings.speedByShow + (sh.id to next))
                                )
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
                    }
                }
                ModeBlendLayer(
                    alpha = radioDeck,
                    interactive = appMode == AppMode.RADIO,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                // 7a. 直播态：没有进度可拖，改用同高的 LIVE 指示灯条（避免空进度槽与无效拖拽）
                TunerLiveStatusRow(
                    isLive = lockedRadio != null,
                    isPlaying = isPlaying,
                    isBuffering = isPlayerBuffering
                )

                Spacer(modifier = Modifier.height(22.dp))

                // 8a. 直播态三键拨盘：上一台 / 播放暂停 / 下一台（倍速与快进快退对直播流无意义）
                RadioControlRow(
                    enabled = !radioEmpty,
                    isPlaying = isPlaying,
                    onPrevStation = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        prevRadioStation()
                    },
                    onPlayPause = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        isPlaying = !isPlaying
                    },
                    onNextStation = {
                        haptics.buttonTap()
                        sounds.playButtonTap()
                        nextRadioStation()
                    },
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 9. Baked micro-perforation speaker grille strip — tall field running down to the lip
            MicroGrilleStrip(
                isPlaying = isPlaying && (appMode == AppMode.RADIO || activeEpisode != null),
                modifier = Modifier.padding(horizontal = 32.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    // 左上角按钮：从左向右滑出的全屏菜单（播客库 / 电台库）
    FullScreenSidePanel(
        visible = showLibrarySheet,
        edge = SidePanelEdge.Start,
        onDismissRequest = { showLibrarySheet = false }
    ) {
        LibrarySheet(
            appMode = appMode,
            startOnDiscover = libraryOpenOnDiscover,
            allShows = shows,
            radioStations = radioStations.toList(),
            activeRadioId = lockedRadio?.id,
            onPlayRadio = { st ->
                currentFreq = st.frequency
                isPlaying = true
                // 面板关闭由全屏侧滑菜单统一收场，这里只负责起播
                haptics.stationLock()
                sounds.playStationLock()
            },
            onSubscribeRadio = { st -> subscribeRadioStation(st) },
            onUnsubscribeRadio = { st -> unsubscribeRadioStation(st) },
            bookmarks = bookmarks,
            activeShowId = activeShow?.id,
            activeEpisodeId = activeEpisode?.id,
            episodeProgress = episodePositions.toMap(),
            episodeUpdatedAt = episodeUpdatedAt.toMap(),
            onPlayEpisode = { show, ep -> playEpisodeInTuner(show, ep) },
            onOpenEpisodeNotes = { show, ep ->
                // 长按菜单「查看单集」：与主界面点单集信息区同一套节目详情弹窗
                notesTargetShowId = show.id
                notesTargetEpisodeId = ep.id
                showNotesSheet = true
            },
            onRemoveListening = { _, ep ->
                // 清掉该集续播点 → 从「在听」消失；若播放器正停在这一集，连位置一起归零并暂停，
                // 否则播放回写会把进度又写回去，列表里马上又冒出来。
                val wasActive = ep.id == activeEpisode?.id
                episodePositions[ep.id] = 0
                episodeUpdatedAt.remove(ep.id)
                if (wasActive) {
                    isPlaying = false
                    mediaController?.takeIf { it.currentMediaItem?.mediaId == ep.id }?.seekTo(0L)
                }
                scope.launch { repository.saveProgress(ep.id, 0) }
            },
            onRestoreListening = { _, ep, pos ->
                // 撤销移除：只恢复续播点，不改变当前播放状态。
                // 若移除时正停在该集，播放器位置已被归零并暂停，这里必须一并把播放器 seek 回原位，
                // 否则 250ms 的进度回写循环会立刻用播放器的 0 覆盖内存进度，条目再次从「在听」消失。
                if (ep.id == activeEpisode?.id) {
                    mediaController
                        ?.takeIf { it.currentMediaItem?.mediaId == ep.id }
                        ?.seekTo(pos.toLong() * 1000L)
                }
                episodePositions[ep.id] = pos
                episodeUpdatedAt[ep.id] = System.currentTimeMillis()
                scope.launch { repository.saveProgress(ep.id, pos) }
            },
            onJumpBookmark = { bm ->
                val targetShow = shows.firstOrNull { it.id == bm.showId }
                if (targetShow != null) {
                    activeEpisodeOverrides[targetShow.id] = bm.episodeId
                    episodePositions[bm.episodeId] = bm.positionSec
                    episodeUpdatedAt[bm.episodeId] = System.currentTimeMillis()
                    mediaController?.takeIf { it.currentMediaItem?.mediaId == bm.episodeId }
                        ?.seekTo(bm.positionSec.toLong() * 1000L)
                    val boundFreq = dialBindings[targetShow.id]
                    clearRoaming()
                    if (boundFreq != null) {
                        currentFreq = boundFreq
                    } else {
                        roamingShowId = targetShow.id
                    }
                    isPlaying = true
                }
            },
            onDeleteBookmark = { bm ->
                bookmarks.remove(bm)
                scope.launch { repository.deleteBookmark(bm.id) }
            },
            onAddRssFeed = { url -> addRssSubscription(url) },
            onSubscribeDiscover = { item -> subscribeFromDirectory(item) },
            downloadStatesFlow = downloadManager.states,
            onDownloadEpisode = { show, ep -> startEpisodeDownload(show, ep) },
            onCancelDownload = { _, ep -> cancelEpisodeDownload(ep) },
            onDeleteDownload = { _, ep -> deleteEpisodeDownload(ep) },
            onOpenShowDetail = { show ->
                // 不关闭资料库：详情盖在库之上，关闭详情后仍回到原来的订阅列表，而不是跳回首页
                showDetailId = show.id
                // 打开详情即静默同步订阅源：补全缺失的封面 / 简介 / 主播，并合并新单集
                if (show.feedUrl != null) {
                    scope.launch { refreshSubscription(show) }
                }
            },
            onUnsubscribeShow = { show -> unsubscribeShow(show) },
            onDismiss = { showLibrarySheet = false }
        )
    }

    val detailShow = showDetailId?.let { id -> shows.firstOrNull { it.id == id } }
    if (detailShow != null) {
        ShowDetailSheet(
            show = detailShow,
            activeEpisodeId = if (activeShow?.id == detailShow.id) activeEpisode?.id else null,
            downloadStatesFlow = downloadManager.states,
            onDownloadEpisode = { ep -> startEpisodeDownload(detailShow, ep) },
            onCancelDownload = { ep -> cancelEpisodeDownload(ep) },
            onRetryDownload = { ep -> startEpisodeDownload(detailShow, ep) },
            onPlayEpisode = { ep ->
                playEpisodeInTuner(detailShow, ep)
                showDetailId = null
                showLibrarySheet = false
            },
            onDismiss = { showDetailId = null }
        )
    }

    // 节目详情弹窗：内容按打开时绑定的节目/单集解析，不跟随调频播放位漂移
    val notesShow = notesTargetShowId?.let { id -> shows.firstOrNull { it.id == id } } ?: activeShow
    val notesEpisode = notesShow?.let { sh ->
        notesTargetEpisodeId?.let { id -> sh.episodes.firstOrNull { it.id == id } } ?: sh.episodes.firstOrNull()
    }
    if (showNotesSheet && notesShow != null && notesEpisode != null) {
        val notesBookmarks = remember(notesEpisode.id, bookmarks.toList()) {
            bookmarks.filter { it.episodeId == notesEpisode.id }
        }
        ShowNotesSheet(
            show = notesShow,
            episode = notesEpisode,
            episodeBookmarks = notesBookmarks,
            downloadStatesFlow = downloadManager.states,
            onDownloadEpisode = { startEpisodeDownload(notesShow, notesEpisode) },
            onCancelDownload = { cancelEpisodeDownload(notesEpisode) },
            onRetryDownload = { startEpisodeDownload(notesShow, notesEpisode) },
            onJumpToSec = { sec ->
                if (activeEpisode?.id == notesEpisode.id) {
                    seekActiveTo(sec)
                    haptics.ratchetTick()
                    sounds.playRatchetTick()
                } else {
                    // 弹窗绑定的单集与当前播放位不一致（如表盘换台后漫游换了节目）：切回该节目再起播
                    playEpisodeInTuner(notesShow, notesEpisode)
                }
            },
            onSelectEpisode = { ep -> playEpisodeInTuner(notesShow, ep) },
            onDismiss = { showNotesSheet = false }
        )
    }

    radioInfoStation?.let { station ->
        RadioDetailDialog(
            initial = station,
            alreadySubscribed = true,
            onPlay = {
                radioInfoStation = null
                isPlaying = true
                haptics.stationLock()
                sounds.playStationLock()
            },
            onDismiss = { radioInfoStation = null }
        )
    }

    // 右上角按钮：从右向左滑出的全屏菜单（设置）
    FullScreenSidePanel(
        visible = showSettingsSheet,
        edge = SidePanelEdge.End,
        onDismissRequest = { showSettingsSheet = false }
    ) {
        SettingsSheet(
            settings = settings,
            onUpdateSettings = onUpdateSettings,
            onDismiss = { showSettingsSheet = false },
            onBuildBackup = { BackupCodec.encode(buildBackupDocument()) },
            onApplyBackup = { doc, mode -> applyBackupDocument(doc, mode) }
        )
    }

    // 轻提示置于最上层：全屏菜单打开时（如菜单内退订成功）依然可见
    TunerToast(
        text = toastText,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 102.dp)
    )
    }
}

/** 播客单集播放失败的原因文案：委托给纯函数 [playbackErrorCopy]，便于单测穷举错误码分支 */
private fun describePlaybackError(error: PlaybackException): String = playbackErrorCopy(error.errorCode)

/** 信息区空态（固定 96dp 内的紧凑版式）：图标 + 标题 / 说明 + 直达「发现」的胶囊；切换模式时不改变整页高度 */
@Composable
private fun CompactEmptyDeck(
    title: String,
    subtitle: String,
    onDiscover: () -> Unit
) {
    val palette = LocalPocketPalette.current
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        EmptyDeckGlyph(tint = palette.inkMuted, glyphSize = 26.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = title,
                color = palette.inkSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.3.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = palette.inkMuted,
                fontSize = 11.5.sp,
                letterSpacing = 0.2.sp,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(palette.coral)
                    .clickable(onClick = onDiscover)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "去发现添加",
                    color = Color(0xFFFDFAF7),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
