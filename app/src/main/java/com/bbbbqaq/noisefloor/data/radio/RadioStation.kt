package com.bbbbqaq.noisefloor.data.radio

import com.bbbbqaq.noisefloor.data.DialSlot
import com.bbbbqaq.noisefloor.data.DirectoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 无线广播电台：与播客订阅完全独立的一套内容，流地址为真实在线广播（MP3 / AAC / HLS）。
 * frequency 为表盘落位频点（88.0–108.0 MHz），0f 表示尚未分配频点。
 */
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    override val frequency: Float = 0f,
    val region: String = "",
    val tags: String = "",
    val codec: String = "",
    val homepage: String = "",
    val favicon: String? = null,
    /** 目录给出的码率（kbps），0 表示未知；仅用于去重排序与副标题兜底，不直接展示编码格式 */
    val bitrate: Int = 0
) : DialSlot {

    /**
     * 列表/详情副标题：地区 + 标签（去掉对普通听众无意义的 AAC/MP3 编码字样）。
     * 两者都缺时退化为音质档位描述，避免把编码格式当成卖点。
     */
    /** 只保留省份/城市：目录里所有电台都来自国内，国家名「中国」不重复展示；旧数据里的「中国 · 广东」也会被剥掉 */
    fun localRegion(): String =
        region.split("·").map { it.trim() }.filter { it.isNotBlank() && it != "中国" }.joinToString(" · ")

    fun subtitle(): String {
        val base = listOf(localRegion(), tags).filter { it.isNotBlank() }.joinToString(" · ")
        if (base.isNotBlank()) return base
        return when {
            bitrate >= 128 -> "高音质广播"
            bitrate > 0 -> "标准音质广播"
            else -> "在线广播"
        }
    }
}

/**
 * 调频FM 电台目录工具：不预置任何内置电台，内容全部来自用户在「发现」里订阅的真实在线电台。
 */
object RadioStationCatalog {

    /**
     * 为从在线目录新加入的电台分配一个与现有台位不冲突的频点。
     * 空盘时优先落在大盘中部（98 附近），避免第一台就贴在刻度最左端、指针压住 88 刻度与 FM 字样。
     */
    fun allocateFrequency(existing: List<RadioStation>): Float {
        val grid = generateSequence(88.1f) { f -> ((f + 0.2f) * 10f).roundToInt() / 10f }
            .takeWhile { it <= 107.9f }
            .toList()
        val clearances = grid.map { f -> existing.minOfOrNull { abs(it.frequency - f) } ?: 10f }
        val maxClearance = clearances.maxOrNull() ?: 10f
        // 优先挑与邻台至少隔开 6 MHz 的候选，在这些候选中取离表盘中心最近的，避免第一/第二台贴边压住刻度
        val preferred = grid.filterIndexed { i, _ -> clearances[i] >= minOf(6.0f, maxClearance) }
        val pool = preferred.ifEmpty { grid.filterIndexed { i, _ -> clearances[i] >= maxClearance - 1e-3f } }
        return pool.minByOrNull { abs(it - 98.1f) } ?: 98.1f
    }
}

/**
 * Radio Browser 公开目录（无需 API Key）：按名称 / 国家 / 标签检索真实在线电台。
 * 仅接受 http/https 直链，遵循 8s 连接 / 12s 读取超时。
 */
object RadioBrowserClient {

    private const val BASE = "https://de1.api.radio-browser.info/json/stations/search"

    private fun cacheKey(query: String, countryCode: String, tag: String, limit: Int): String =
        "radio:${query.trim().lowercase()}|${countryCode.trim().lowercase()}|${tag.trim().lowercase()}|$limit"

    /** 同步探缓存：电台广场首帧即取，命中时不闪「正在读取」 */
    @Suppress("UNCHECKED_CAST")
    fun peekSearch(
        query: String = "",
        countryCode: String = "",
        tag: String = "",
        limit: Int = 40
    ): List<RadioStation>? =
        DirectoryCache.peek(cacheKey(query, countryCode, tag, limit)) as? List<RadioStation>

    suspend fun search(
        query: String = "",
        countryCode: String = "",
        tag: String = "",
        limit: Int = 40
    ): Result<List<RadioStation>> {
        peekSearch(query, countryCode, tag, limit)?.let { return Result.success(it) }
        return withContext(Dispatchers.IO) {
        runCatching {
            val params = mutableListOf(
                "hidebroken=true",
                "limit=$limit",
                "order=votes",
                "reverse=true"
            )
            if (query.isNotBlank()) params += "name=${java.net.URLEncoder.encode(query.trim(), "UTF-8")}"
            if (countryCode.isNotBlank()) params += "countrycode=${java.net.URLEncoder.encode(countryCode.trim(), "UTF-8")}"
            if (tag.isNotBlank()) params += "tag=${java.net.URLEncoder.encode(tag.trim(), "UTF-8")}"
            val url = URL("$BASE?${params.joinToString("&")}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NoiseFloor/0.3 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            val raw = try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("电台目录返回错误（HTTP $code）")
                InputStreamReader(conn.inputStream, Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val arr = JSONArray(raw)
            val seen = HashSet<String>()
            val parsed = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val name = obj.optString("name").trim()
                val stream = obj.optString("url_resolved").ifBlank { obj.optString("url") }.trim()
                val uuid = obj.optString("stationuuid").ifBlank { stream }
                if (name.isBlank() || stream.isBlank()) return@mapNotNull null
                val scheme = runCatching { URL(stream).protocol }.getOrNull()
                if (scheme != "http" && scheme != "https") return@mapNotNull null
                // 目录里有些港澳台/海外网络台被标成了 countrycode=CN，统一剔除，只留大陆电台
                val homepage = obj.optString("homepage").trim()
                if (!isMainlandStation(obj, name, stream, homepage)) return@mapNotNull null
                if (!seen.add(stream)) return@mapNotNull null
                RadioStation(
                    id = "rb-$uuid",
                    name = name,
                    streamUrl = stream,
                    region = localizeRegion(obj.optString("state")),
                    tags = obj.optString("tags").split(',').map { it.trim() }.filter { it.isNotBlank() }
                        .map { localizeTag(it) }
                        .distinctBy { it.lowercase() }
                        .take(3).joinToString(", "),
                    codec = obj.optString("codec"),
                    homepage = homepage,
                    favicon = obj.optString("favicon").ifBlank { null },
                    bitrate = obj.optInt("bitrate", 0).coerceAtLeast(0)
                )
            }
            // 同名同地区的多路流（同一电台的 AAC / MP3 镜像）只保留码率最高的一条，
            // 否则列表里会出现两条名字完全一样、普通听众无法区分的电台
            parsed
                .groupBy { it.name.trim().lowercase().replace(Regex("\\s+"), " ") + "|" + it.region.trim().lowercase() }
                .values
                .map { group -> group.maxWithOrNull(compareBy<RadioStation> { it.bitrate }.thenBy { it.id })!! }
        }.recoverCatching { err ->
            if (err is java.net.SocketTimeoutException) throw IOException("连接电台目录超时，请稍后重试")
            if (err is java.net.UnknownHostException || err is java.net.ConnectException || err is java.net.SocketException) {
                throw IOException("无法连接电台目录，请检查网络")
            }
            // 部分网络/TLS 栈会抛出英文原始信息（如 connection closed），统一换成可读文案
            if (err is javax.net.ssl.SSLException) throw IOException("与电台目录建立安全连接失败，请稍后重试")
            throw err
        }.onSuccess { list ->
            if (list.isNotEmpty()) DirectoryCache.put(cacheKey(query, countryCode, tag, limit), list)
        }
        }
    }
}

/**
 * 判断目录条目是否为中国大陆电台：Radio Browser 的 countrycode=CN 里混有不少
 * 香港 / 澳门 / 台湾以及海外网络台（地区字段写着 Hong Kong SAR / Taiwan Sheng，
 * 或主页挂在 .hk / .tw 等域名上），发现页不应展示这些。
 */
private val NON_MAINLAND_REGION = Regex(
    "hong\\s*kong|macau|macao|taiwan|taipei|kaohsiung|香港|澳门|澳門|台湾|台灣|台北|臺北|高雄|新界|九龙|九龍",
    RegexOption.IGNORE_CASE
)

private val NON_MAINLAND_NAME = Regex(
    "香港|澳门|澳門|台湾|台灣|台北|臺北|高雄|RTHK|香港電台|香港电台|澳廣視|澳广视|台北之音|asia\\s*fm|AsiaFM",
    RegexOption.IGNORE_CASE
)

private val NON_MAINLAND_HOSTS = listOf(
    "zeno.fm", "nitro-server.uk", "mediacp.eu", "brg-radio.com", "tyradio.uk",
    "chinesemusicworld.com", "onfm.org", "uchuu.top"
)

private fun isMainlandStation(
    obj: org.json.JSONObject,
    name: String,
    stream: String,
    homepage: String
): Boolean {
    val cc = obj.optString("countrycode").trim()
    if (cc.isNotEmpty() && !cc.equals("CN", ignoreCase = true)) return false
    val regionText = obj.optString("state").trim() + " " + obj.optString("country").trim()
    if (NON_MAINLAND_REGION.containsMatchIn(regionText)) return false
    if (NON_MAINLAND_NAME.containsMatchIn(name)) return false
    val hosts = listOfNotNull(
        runCatching { URL(homepage).host }.getOrNull(),
        runCatching { URL(stream).host }.getOrNull()
    ).map { it.lowercase() }
    for (h in hosts) {
        if (h.endsWith(".hk") || h.endsWith(".tw") || h.endsWith(".mo")) return false
        if (NON_MAINLAND_HOSTS.any { h == it || h.endsWith(".$it") }) return false
    }
    return true
}

/** 目录里的英文标签译成中文；未收录的原样保留 */
private val TAG_ZH: Map<String, String> = mapOf(
    "news" to "新闻", "information" to "资讯", "talk" to "谈话", "public radio" to "公共广播",
    "community radio" to "社区电台", "music" to "音乐", "pop" to "流行", "rock" to "摇滚",
    "classical" to "古典", "jazz" to "爵士", "oldies" to "怀旧金曲", "sports" to "体育",
    "culture" to "文化", "variety" to "综艺", "entertainment" to "娱乐", "comedy" to "喜剧",
    "drama" to "戏剧", "folk" to "民谣", "country" to "乡村", "dance" to "舞曲",
    "electronic" to "电子", "hip hop" to "嘻哈", "hip-hop" to "嘻哈", "rnb" to "节奏蓝调",
    "r&b" to "节奏蓝调", "blues" to "蓝调", "soul" to "灵魂乐", "reggae" to "雷鬼",
    "latin" to "拉丁", "hits" to "热门金曲", "top 40" to "流行金曲", "adult contemporary" to "成人当代",
    "easy listening" to "轻音乐", "instrumental" to "器乐", "ambient" to "氛围", "chillout" to "舒缓",
    "acoustic" to "原声", "chinese" to "华语", "mandarin" to "普通话", "cantonese" to "粤语",
    "regional" to "地方", "local" to "本地", "local music" to "本地音乐", "city" to "城市",
    "university" to "校园", "business" to "财经", "finance" to "财经", "traffic" to "交通",
    "weather" to "天气", "science" to "科学", "technology" to "科技", "health" to "健康",
    "lifestyle" to "生活", "kids" to "少儿", "children" to "少儿", "education" to "教育",
    "religion" to "宗教", "religious" to "宗教", "government" to "政务", "politics" to "时政",
    "history" to "历史", "arts" to "艺术", "anime" to "动漫", "gospel" to "福音", "metal" to "金属",
    "punk" to "朋克", "funk" to "放克", "disco" to "迪斯科", "house" to "浩室", "techno" to "电子舞曲",
    "alternative" to "另类", "indie" to "独立", "soul music" to "灵魂乐", "country music" to "乡村音乐",
    "pop music" to "流行音乐", "news talk" to "新闻谈话", "talk news" to "新闻谈话", "base" to "综合",
    "news and talk" to "新闻谈话", "talk radio" to "谈话电台", "public" to "公共广播",
    "meditation" to "冥想", "relax" to "放松", "sleep" to "助眠", "chill" to "舒缓",
    "world" to "世界音乐", "world music" to "世界音乐", "traditional" to "传统", "love songs" to "情歌",
    "classic rock" to "经典摇滚", "hard rock" to "硬摇滚", "pop rock" to "流行摇滚", "indie rock" to "独立摇滚",
    "dance music" to "舞曲", "electronic dance" to "电子舞曲", "top40" to "流行金曲", "old school" to "复古",
    "retro" to "复古", "60s" to "60年代", "70s" to "70年代", "80s" to "80年代", "90s" to "90年代",
    "2000s" to "00年代", "chinese music" to "华语音乐", "mandopop" to "华语流行", "cantopop" to "粤语流行",
    "audiobooks" to "有声书", "books" to "读书", "literature" to "文学", "games" to "游戏", "hiphop" to "嘻哈"
)

private fun localizeTag(raw: String): String {
    val key = raw.trim().lowercase()
    return TAG_ZH[key] ?: raw.trim()
}

/** 已落库的标签串按当前词表重新本地化（旧版本存下的英文标签在启动时回填）；已是中文的原样保留 */
fun normalizeStoredTags(raw: String): String =
    raw.split(',').map { it.trim() }.filter { it.isNotBlank() }
        .map { localizeTag(it) }
        .distinctBy { it.lowercase() }
        .joinToString(", ")

/** 已落库的地区串按当前词表重新归一（旧版本存下的拼音省份在启动时回填） */
fun normalizeStoredRegion(raw: String): String = localizeRegion(raw)

/** 目录里的省份/城市拼音归一成中文，未收录的原样保留 */
private val REGION_ZH: Map<String, String> = mapOf(
    "beijing" to "北京", "shanghai" to "上海", "tianjin" to "天津", "chongqing" to "重庆",
    "guangdong" to "广东", "guangdong sheng" to "广东", "guangzhou" to "广州", "shenzhen" to "深圳",
    "zhejiang" to "浙江", "zhejiang sheng" to "浙江", "hangzhou" to "杭州", "ningbo" to "宁波",
    "jiangsu" to "江苏", "jiangsu sheng" to "江苏", "nanjing" to "南京", "suzhou" to "苏州",
    "shandong" to "山东", "shandong sheng" to "山东", "jinan" to "济南", "qingdao" to "青岛",
    "henan" to "河南", "henan sheng" to "河南", "zhengzhou" to "郑州",
    "sichuan" to "四川", "sichuan sheng" to "四川", "chengdu" to "成都",
    "hubei" to "湖北", "hubei sheng" to "湖北", "wuhan" to "武汉",
    "hunan" to "湖南", "hunan sheng" to "湖南", "changsha" to "长沙",
    "hebei" to "河北", "hebei sheng" to "河北", "shijiazhuang" to "石家庄",
    "fujian" to "福建", "fujian sheng" to "福建", "xiamen" to "厦门", "fuzhou" to "福州",
    "anhui" to "安徽", "anhui sheng" to "安徽", "hefei" to "合肥",
    "jiangxi" to "江西", "jiangxi sheng" to "江西", "nanchang" to "南昌",
    "shaanxi" to "陕西", "shaanxi sheng" to "陕西", "xian" to "西安", "xi'an" to "西安",
    "shanxi" to "山西", "shanxi sheng" to "山西", "taiyuan" to "太原",
    "yunnan" to "云南", "yunnan sheng" to "云南", "kunming" to "昆明",
    "guizhou" to "贵州", "guizhou sheng" to "贵州", "guiyang" to "贵阳",
    "guangxi" to "广西", "guangxi zhuangzu zizhiqu" to "广西", "nanning" to "南宁",
    "hainan" to "海南", "hainan sheng" to "海南", "haikou" to "海口",
    "liaoning" to "辽宁", "liaoning sheng" to "辽宁", "shenyang" to "沈阳", "dalian" to "大连",
    "jilin" to "吉林", "jilin sheng" to "吉林", "changchun" to "长春",
    "heilongjiang" to "黑龙江", "heilongjiang sheng" to "黑龙江", "harbin" to "哈尔滨",
    "neimenggu" to "内蒙古", "inner mongolia" to "内蒙古", "hohhot" to "呼和浩特",
    "xinjiang" to "新疆", "xinjiang uyghur zizhiqu" to "新疆", "urumqi" to "乌鲁木齐",
    "ningxia" to "宁夏", "ningxia huizu zizhiqu" to "宁夏", "yinchuan" to "银川",
    "qinghai" to "青海", "qinghai sheng" to "青海", "xining" to "西宁",
    "gansu" to "甘肃", "gansu sheng" to "甘肃", "lanzhou" to "兰州",
    "xizang" to "西藏", "tibet" to "西藏", "lhasa" to "拉萨",
    "hong kong" to "中国香港", "macau" to "中国澳门", "macao" to "中国澳门",
    "taiwan" to "中国台湾", "taipei" to "中国台湾"
)

private fun localizeRegion(raw: String): String = REGION_ZH[raw.trim().lowercase()] ?: raw.trim()
