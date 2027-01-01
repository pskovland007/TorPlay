package com.torplay.tv

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException

class SearchEngine(private val storage: StorageManager) {

    private val client: OkHttpClient
        get() = NetworkHelper.getExternalClient(storage, connectSec = 6L, readSec = 9L)

    private fun probeClient(overrideConfig: NetworkHelper.NetworkConfig? = null): OkHttpClient {
        return NetworkHelper.getExternalClient(storage, connectSec = 5L, readSec = 6L, overrideConfig = overrideConfig)
    }

    private val publicJacRedMirrors = listOf(
        "https://jac-red.ru",
        "https://jacred.xyz",
        "https://jr.maxvol.pro",
        "https://jac.red",
        "https://jacred.pro"
    )

    private val fallbackRutorMirrors = listOf(
        "https://rutor.is",
        "http://rutor.info"
    )

    suspend fun search(query: String, preferredYear: String = ""): SearchResponse = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return@withContext SearchResponse(emptyList(), "", "Пустой запрос")
        }

        val customUrl = storage.customParserUrl
        val allowPublicJacRed = storage.usePublicJacRed
        val allowRutor = storage.useRutorFallback

        if (customUrl.isBlank() && !allowPublicJacRed && !allowRutor) {
            return@withContext SearchResponse(
                items = emptyList(),
                sourceName = "",
                error = "Все источники поиска отключены в настройках"
            )
        }

        val errors = CopyOnWriteArrayList<String>()
        val anyValidEmpty = AtomicBoolean(false)

        // 1. Custom user parser (Torznab XML or JacRed/Jackett JSON)
        if (customUrl.isNotBlank()) {
            val apiKey = storage.parserApiKey
            val customItems = if (isTorznabXmlUrl(customUrl)) {
                runCatching { queryTorznab(customUrl, apiKey, cleanQuery) }
                    .onFailure { errors.add("Jackett: ${shortError(it)}") }
                    .getOrNull()
            } else {
                runCatching { queryJacRedSmart(client, customUrl, apiKey, cleanQuery) }
                    .onFailure { errors.add("Свой парсер: ${shortError(it)}") }
                    .getOrNull()
            }

            if (customItems != null) {
                if (customItems.isNotEmpty()) {
                    return@withContext SearchResponse(
                        items = sortAndDeduplicate(customItems, preferredYear),
                        sourceName = hostLabel(customUrl)
                    )
                } else {
                    anyValidEmpty.set(true)
                }
            }
        }

        // 2. Built-in public JacRed mirrors (parallel race — first non-empty wins, slow/dead mirrors cancelled)
        if (allowPublicJacRed) {
            val orderedMirrors = buildOrderedPublicMirrors()
            val winner = raceMirrors(orderedMirrors, errors, anyValidEmpty) { mirror ->
                queryJacRedSmart(client, mirror, "", cleanQuery)
            }
            if (winner != null) {
                lastWorkingJacRedMirror = winner.first
                return@withContext SearchResponse(
                    items = sortAndDeduplicate(winner.second, preferredYear),
                    sourceName = "JacRed (${hostLabel(winner.first)})"
                )
            }
        }

        // 3. Direct fallback parser (Rutor open mirrors in parallel)
        if (allowRutor) {
            val rutorMirrors = linkedSetOf(storage.rutorMirrorUrl).apply {
                addAll(fallbackRutorMirrors)
            }.filter { it.isNotBlank() }

            val rutorWinner = raceMirrors(rutorMirrors, errors, anyValidEmpty) { mirror ->
                queryRutorHtml(mirror, cleanQuery)
            }
            if (rutorWinner != null) {
                return@withContext SearchResponse(
                    items = sortAndDeduplicate(rutorWinner.second, preferredYear),
                    sourceName = "Rutor (${hostLabel(rutorWinner.first)})"
                )
            }
        }

        // If at least one mirror returned valid JSON/HTML with 0 items, don't mask it with another dead mirror's timeout
        val summaryError = if (anyValidEmpty.get()) {
            null
        } else if (errors.isNotEmpty()) {
            "Источники не ответили (${errors.first()})"
        } else {
            null
        }
        SearchResponse(emptyList(), "", summaryError)
    }

    private suspend fun raceMirrors(
        mirrors: List<String>,
        errors: CopyOnWriteArrayList<String>,
        anyValidEmpty: AtomicBoolean,
        fetcher: (String) -> List<TorrentItem>
    ): Pair<String, List<TorrentItem>>? = coroutineScope {
        if (mirrors.isEmpty()) return@coroutineScope null
        val winner = CompletableDeferred<Pair<String, List<TorrentItem>>?>()
        val remaining = AtomicInteger(mirrors.size)
        val jobs = mutableListOf<Job>()

        for (mirror in mirrors) {
            val job = launch(Dispatchers.IO) {
                try {
                    val items = fetcher(mirror)
                    if (items.isNotEmpty()) {
                        winner.complete(mirror to items)
                    } else {
                        anyValidEmpty.set(true)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Exception) {
                    errors.add("${hostLabel(mirror)}: ${shortError(err)}")
                } finally {
                    if (remaining.decrementAndGet() == 0 && !winner.isCompleted) {
                        winner.complete(null)
                    }
                }
            }
            jobs.add(job)
        }

        val result = winner.await()
        for (job in jobs) {
            if (job.isActive) job.cancel()
        }
        result
    }

    private fun buildOrderedPublicMirrors(): List<String> {
        val pref = lastWorkingJacRedMirror
        if (pref.isBlank() || pref !in publicJacRedMirrors) return publicJacRedMirrors
        val out = ArrayList<String>(publicJacRedMirrors.size)
        out.add(pref)
        for (m in publicJacRedMirrors) {
            if (m != pref) out.add(m)
        }
        return out
    }

    suspend fun checkMirrors(
        customUrl: String,
        apiKey: String,
        rutorUrl: String,
        networkOverride: NetworkHelper.NetworkConfig? = null
    ): List<MirrorCheckResult> = withContext(Dispatchers.IO) {
        val probeHttp = probeClient(networkOverride)
        val tasks = mutableListOf<suspend () -> MirrorCheckResult>()

        val cleanCustom = customUrl.trim().trimEnd('/')
        if (cleanCustom.isNotBlank()) {
            tasks.add {
                if (isTorznabXmlUrl(cleanCustom)) {
                    probeTorznabEndpoint("Свой: ${hostLabel(cleanCustom)}", cleanCustom, apiKey.trim(), probeHttp)
                } else {
                    probeJacRedEndpoint("Свой: ${hostLabel(cleanCustom)}", cleanCustom, apiKey.trim(), probeHttp)
                }
            }
        }

        for (mirror in publicJacRedMirrors) {
            tasks.add {
                probeJacRedEndpoint("JacRed (${hostLabel(mirror)})", mirror, "", probeHttp)
            }
        }

        val cleanRutor = rutorUrl.trim().trimEnd('/').ifBlank { StorageManager.DEFAULT_RUTOR_MIRROR }
        tasks.add {
            probeRutorEndpoint("Rutor (${hostLabel(cleanRutor)})", cleanRutor, probeHttp)
        }

        coroutineScope {
            tasks.map { task ->
                async { task() }
            }.awaitAll()
        }
    }

    private fun probeJacRedEndpoint(
        name: String,
        baseUrl: String,
        apiKey: String,
        httpClient: OkHttpClient
    ): MirrorCheckResult {
        val started = SystemClock.elapsedRealtime()
        return try {
            val items = queryJacRedSmart(httpClient, baseUrl, apiKey, PROBE_QUERY)
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
            if (items.isNotEmpty()) {
                MirrorCheckResult(
                    name = name,
                    url = baseUrl,
                    ok = true,
                    latencyMs = elapsed,
                    detail = "OK (${items.size} разд.)"
                )
            } else {
                MirrorCheckResult(
                    name = name,
                    url = baseUrl,
                    ok = false,
                    latencyMs = elapsed,
                    detail = "Пусто (0 разд.)"
                )
            }
        } catch (err: Exception) {
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
            MirrorCheckResult(
                name = name,
                url = baseUrl,
                ok = false,
                latencyMs = elapsed,
                detail = shortError(err)
            )
        }
    }

    private fun probeTorznabEndpoint(
        name: String,
        baseUrl: String,
        apiKey: String,
        httpClient: OkHttpClient
    ): MirrorCheckResult {
        val started = SystemClock.elapsedRealtime()
        val sep = if (baseUrl.contains("?")) "&" else "?"
        val probeUrl = buildString {
            append(baseUrl).append(sep).append("t=caps")
            if (apiKey.isNotBlank() && !baseUrl.contains("apikey=", ignoreCase = true)) {
                append("&apikey=").append(URLEncoder.encode(apiKey, "UTF-8"))
            }
        }
        val req = try {
            Request.Builder()
                .url(probeUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
                .build()
        } catch (_: IllegalArgumentException) {
            return MirrorCheckResult(name, baseUrl, false, 0L, "Неверный URL")
        }
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                val ok = resp.isSuccessful && (body.contains("<caps", ignoreCase = true) || body.contains("<rss", ignoreCase = true))
                val detail = when {
                    ok -> "OK (Torznab)"
                    resp.isSuccessful -> "Некорректный XML"
                    else -> "HTTP ${resp.code}"
                }
                MirrorCheckResult(name, baseUrl, ok, elapsed, detail)
            }
        } catch (err: Exception) {
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
            MirrorCheckResult(name, baseUrl, false, elapsed, shortError(err))
        }
    }

    private fun probeRutorEndpoint(
        name: String,
        baseUrl: String,
        httpClient: OkHttpClient
    ): MirrorCheckResult {
        val started = SystemClock.elapsedRealtime()
        val req = try {
            Request.Builder()
                .url("${baseUrl.trimEnd('/')}/")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,*/*")
                .build()
        } catch (_: IllegalArgumentException) {
            return MirrorCheckResult(name, baseUrl, false, 0L, "Неверный URL")
        }
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return@use MirrorCheckResult(name, baseUrl, false, elapsed, "HTTP ${resp.code}")
                }
                val html = resp.body?.string().orEmpty()
                val looksLikeRutor = html.contains("/torrent/", ignoreCase = true) ||
                    html.contains("rutor", ignoreCase = true)
                MirrorCheckResult(
                    name = name,
                    url = baseUrl,
                    ok = looksLikeRutor,
                    latencyMs = elapsed,
                    detail = if (looksLikeRutor) "OK" else "Заглушка"
                )
            }
        } catch (err: Exception) {
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
            MirrorCheckResult(name, baseUrl, false, elapsed, shortError(err))
        }
    }

    private fun shortError(err: Throwable): String {
        return when (err) {
            is SocketTimeoutException -> "Таймаут"
            is UnknownHostException -> "Нет DNS / сети"
            is SSLException -> "Ошибка SSL"
            else -> err.message?.take(34)?.ifBlank { "Нет ответа" } ?: "Нет ответа"
        }
    }

    private fun isTorznabXmlUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (lower.contains("torznab")) return true
        return lower.contains("/api/v2.0/indexers") && lower.contains("/results/torznab")
    }

    private fun buildJacRedV1Url(baseUrl: String, apiKey: String, query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val normalized = baseUrl.trimEnd('/')
        return buildString {
            append(normalized)
            if (!normalized.contains("/api/v1.0/torrents", ignoreCase = true)) {
                append("/api/v1.0/torrents")
            }
            val sep = if (contains("?")) "&" else "?"
            append(sep).append("search=").append(encoded)
            if (apiKey.isNotBlank() && !contains("apikey=", ignoreCase = true)) {
                append("&apikey=").append(URLEncoder.encode(apiKey, "UTF-8"))
            }
        }
    }

    private fun buildJacRedV2Url(baseUrl: String, apiKey: String, query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val normalized = baseUrl.trimEnd('/')
        return buildString {
            append(normalized)
            if (!normalized.contains("/api/v2.0/indexers", ignoreCase = true)) {
                append("/api/v2.0/indexers/all/results")
            }
            val sep = if (contains("?")) "&" else "?"
            append(sep).append("Query=").append(encoded)
            if (!contains("apikey=", ignoreCase = true)) {
                append("&apikey=").append(URLEncoder.encode(apiKey, "UTF-8"))
            }
        }
    }

    private fun queryJacRedSmart(
        httpClient: OkHttpClient,
        baseUrl: String,
        apiKey: String,
        query: String
    ): List<TorrentItem> {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val candidateUrls = when {
            cleanBase.contains("/api/v2.0/indexers", ignoreCase = true) -> {
                listOf(buildJacRedV2Url(cleanBase, apiKey, query))
            }
            cleanBase.contains("/api/v1.0/torrents", ignoreCase = true) -> {
                listOf(buildJacRedV1Url(cleanBase, apiKey, query))
            }
            else -> {
                listOf(
                    buildJacRedV1Url(cleanBase, apiKey, query),
                    buildJacRedV2Url(cleanBase, apiKey, query)
                )
            }
        }

        var lastError: Throwable? = null
        var sawValidEmpty = false

        for (url in candidateUrls) {
            try {
                val items = executeJacRedJsonRequest(httpClient, url)
                if (items.isNotEmpty()) {
                    return items
                }
                sawValidEmpty = true
            } catch (err: Exception) {
                lastError = err
            }
        }

        if (sawValidEmpty) return emptyList()
        throw (lastError ?: IllegalStateException("Нет ответа"))
    }

    private fun executeJacRedJsonRequest(httpClient: OkHttpClient, url: String): List<TorrentItem> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty().trim()
            if (body.isBlank()) {
                throw IllegalStateException("Пустой ответ")
            }
            if (!body.startsWith("[") && !body.startsWith("{")) {
                throw IllegalStateException("HTML / заглушка")
            }

            val array = if (body.startsWith("[")) {
                JSONArray(body)
            } else {
                val root = JSONObject(body)
                root.optJSONArray("Results")
                    ?: root.optJSONArray("results")
                    ?: root.optJSONArray("torrents")
                    ?: throw IllegalStateException("Некорректный JSON")
            }

            val list = mutableListOf<TorrentItem>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").ifBlank { obj.optString("Title") }.trim()
                val magnet = obj.optString("magnet").ifBlank { obj.optString("MagnetUri") }.trim()
                val link = obj.optString("link").ifBlank { obj.optString("Link") }.trim()
                if (title.isBlank() || (magnet.isBlank() && link.isBlank())) continue

                val sizeBytes = obj.optLong("size", obj.optLong("Size", 0L))
                val sizeName = obj.optString("sizeName", "").trim()
                val sid = obj.optInt("sid", obj.optInt("Seeders", 0))
                val pir = obj.optInt("pir", obj.optInt("Peers", 0))
                val tracker = obj.optString("tracker").ifBlank { obj.optString("Tracker") }.trim()
                val createTime = extractJsonDate(obj)

                val qualityInt = obj.optInt("quality", 0)
                val videoType = obj.optString("videotype", "").lowercase(Locale.US)
                val quality = detectQuality(qualityInt, title)
                val isHdr = videoType.contains("hdr") ||
                    videoType.contains("dolby") ||
                    detectHdr(title)

                val voices = mutableListOf<String>()
                val voicesArr = obj.optJSONArray("voices") ?: obj.optJSONArray("Voices")
                if (voicesArr != null) {
                    for (v in 0 until voicesArr.length()) {
                        val voice = voicesArr.optString(v).trim()
                        if (voice.isNotBlank()) voices.add(voice)
                    }
                }

                list.add(
                    TorrentItem(
                        title = title,
                        magnet = magnet,
                        torrentUrl = link,
                        sizeBytes = sizeBytes,
                        sizeText = sizeName,
                        seeds = sid,
                        peers = pir,
                        tracker = tracker,
                        quality = quality,
                        isHdr = isHdr,
                        voices = voices,
                        createTime = createTime
                    )
                )
            }
            return list
        }
    }

    private fun extractJsonDate(obj: JSONObject): Long {
        val keys = listOf(
            "createTime",
            "CreateTime",
            "publishDate",
            "PublishDate",
            "pubDate",
            "date",
            "created"
        )
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val raw = obj.opt(key)
            val parsed = when (raw) {
                is Number -> normalizeEpoch(raw.toLong())
                is String -> parseDateToEpochMillis(raw)
                else -> 0L
            }
            if (parsed > 0L) return parsed
        }
        return 0L
    }

    private fun queryTorznab(baseUrl: String, apiKey: String, query: String): List<TorrentItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val separator = if (baseUrl.contains("?")) "&" else "?"
        val url = buildString {
            append(baseUrl)
            append(separator).append("t=search&q=").append(encoded)
            if (apiKey.isNotBlank() && !baseUrl.contains("apikey=", ignoreCase = true)) {
                append("&apikey=").append(URLEncoder.encode(apiKey, "UTF-8"))
            }
        }

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val xml = response.body?.string().orEmpty()
            if (xml.isBlank()) return emptyList()
            return parseTorznabXml(xml)
        }
    }

    private fun parseTorznabXml(xml: String): List<TorrentItem> {
        val list = mutableListOf<TorrentItem>()
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var inItem = false
        var title = ""
        var link = ""
        var magnet = ""
        var size = 0L
        var seeds = 0
        var peers = 0
        var tracker = "Jackett"
        var createTime = 0L

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase(Locale.US)
                    if (tag == "item") {
                        inItem = true
                        title = ""
                        link = ""
                        magnet = ""
                        size = 0L
                        seeds = 0
                        peers = 0
                        tracker = "Jackett"
                        createTime = 0L
                    } else if (inItem) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> link = parser.nextText().trim()
                            "size" -> size = parser.nextText().trim().toLongOrNull() ?: 0L
                            "pubdate" -> {
                                val rawDate = parser.nextText().trim()
                                val parsed = parseDateToEpochMillis(rawDate)
                                if (parsed > 0L) createTime = parsed
                            }
                            "jackettindexer" -> tracker = parser.nextText().trim().ifBlank { "Jackett" }
                            "enclosure" -> {
                                val encUrl = parser.getAttributeValue(null, "url").orEmpty()
                                if (encUrl.startsWith("magnet:")) magnet = encUrl
                                else if (link.isBlank()) link = encUrl
                                if (size == 0L) {
                                    size = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                                }
                            }
                            "torznab:attr", "attr" -> {
                                val attrName = parser.getAttributeValue(null, "name").orEmpty().lowercase(Locale.US)
                                val attrVal = parser.getAttributeValue(null, "value").orEmpty()
                                when (attrName) {
                                    "seeders" -> seeds = attrVal.toIntOrNull() ?: 0
                                    "peers" -> peers = attrVal.toIntOrNull() ?: 0
                                    "magneturl" -> if (attrVal.startsWith("magnet:")) magnet = attrVal
                                    "size" -> if (size == 0L) size = attrVal.toLongOrNull() ?: 0L
                                    "pubdate", "publishdate" -> {
                                        if (createTime == 0L) {
                                            createTime = parseDateToEpochMillis(attrVal)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", ignoreCase = true) && inItem) {
                        inItem = false
                        if (title.isNotBlank() && (magnet.isNotBlank() || link.isNotBlank())) {
                            list.add(
                                TorrentItem(
                                    title = title,
                                    magnet = magnet,
                                    torrentUrl = link,
                                    sizeBytes = size,
                                    seeds = seeds,
                                    peers = peers,
                                    tracker = tracker,
                                    quality = detectQuality(0, title),
                                    isHdr = detectHdr(title),
                                    createTime = createTime
                                )
                            )
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun queryRutorHtml(baseUrl: String, query: String): List<TorrentItem> {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val url = "${baseUrl.trimEnd('/')}/search/0/0/010/2/$encoded"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val html = response.body?.string().orEmpty()
            if (html.isBlank()) throw IllegalStateException("Пустой ответ")
            val looksLikeRutor = html.contains("rutor", ignoreCase = true) ||
                html.contains("/torrent/", ignoreCase = true) ||
                html.contains("index", ignoreCase = true)
            if (!looksLikeRutor) throw IllegalStateException("Заглушка")
            return parseRutorRows(html)
        }
    }

    private fun parseRutorRows(html: String): List<TorrentItem> {
        val results = mutableListOf<TorrentItem>()
        val rowRegex = Regex(
            "<tr class=\"(?:gai|tum)\">(.*?)</tr>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val firstCellRegex = Regex(
            "<td[^>]*>(.*?)</td>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val htmlTagRegex = Regex("<[^>]+>")
        val magnetRegex = Regex(
            "href=\"(magnet:\\?xt=urn:btih:[^\"]+)\"",
            RegexOption.IGNORE_CASE
        )
        val titleRegex = Regex(
            "<a href=\"/torrent/[^\"]+\">([^<]+)</a>",
            RegexOption.IGNORE_CASE
        )
        val sizeRegex = Regex(
            "<td align=\"right\">([^<]+?(?:GB|MB|ГБ|МБ))</td>",
            RegexOption.IGNORE_CASE
        )
        val seedsRegex = Regex(
            "<span class=\"green\">.*?(\\d+)\\s*</span>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )

        for (match in rowRegex.findAll(html)) {
            val row = match.groupValues[1]
            val magnet = magnetRegex.find(row)?.groupValues?.get(1)
                ?.replace("&amp;", "&")
                ?.trim()
                .orEmpty()
            if (magnet.isBlank()) continue

            val rawTitle = titleRegex.find(row)?.groupValues?.get(1).orEmpty()
            val title = decodeHtmlEntities(rawTitle).trim()
            if (title.isBlank()) continue

            val rawDateCell = firstCellRegex.find(row)?.groupValues?.get(1).orEmpty()
            val cleanDateText = decodeHtmlEntities(htmlTagRegex.replace(rawDateCell, " ")).trim()
            val createTime = parseDateToEpochMillis(cleanDateText)

            val sizeText = decodeHtmlEntities(sizeRegex.find(row)?.groupValues?.get(1).orEmpty()).trim()
            val sizeBytes = parseHumanSizeToBytes(sizeText)
            val seeds = seedsRegex.find(row)?.groupValues?.get(1)?.toIntOrNull() ?: 0

            results.add(
                TorrentItem(
                    title = title,
                    magnet = magnet,
                    sizeBytes = sizeBytes,
                    sizeText = sizeText,
                    seeds = seeds,
                    tracker = "rutor",
                    quality = detectQuality(0, title),
                    isHdr = detectHdr(title),
                    createTime = createTime
                )
            )
        }
        return results
    }

    private fun parseDateToEpochMillis(raw: String): Long {
        val text = raw
            .replace("&nbsp;", " ")
            .replace('\u00A0', ' ')
            .trim()
        if (text.isBlank()) return 0L

        if (EPOCH_REGEX.matches(text)) {
            val num = text.toLongOrNull() ?: return 0L
            return normalizeEpoch(num)
        }

        ISO_DATE_REGEX.find(text)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return 0L
            val month = m.groupValues[2].toIntOrNull() ?: return 0L
            val day = m.groupValues[3].toIntOrNull() ?: return 0L
            val hasTime = m.groupValues[4].isNotEmpty()
            val hour = m.groupValues[4].toIntOrNull() ?: 12
            val minute = m.groupValues[5].toIntOrNull() ?: 0
            val second = m.groupValues[6].toIntOrNull() ?: 0
            val tz = m.groupValues[7]
            return buildUtcMillis(year, month, day, hour, minute, second, if (hasTime) tz else "")
        }

        RFC_DATE_REGEX.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return 0L
            val month = parseMonthName(m.groupValues[2]) ?: return 0L
            val rawYear = m.groupValues[3].toIntOrNull() ?: return 0L
            val year = normalizeYear(rawYear)
            val hasTime = m.groupValues[4].isNotEmpty()
            val hour = m.groupValues[4].toIntOrNull() ?: 12
            val minute = m.groupValues[5].toIntOrNull() ?: 0
            val second = m.groupValues[6].toIntOrNull() ?: 0
            val tz = m.groupValues[7]
            return buildUtcMillis(year, month, day, hour, minute, second, if (hasTime) tz else "")
        }

        HUMAN_DATE_REGEX.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return 0L
            val month = parseMonthName(m.groupValues[2]) ?: return 0L
            val rawYear = m.groupValues[3].toIntOrNull() ?: return 0L
            val year = normalizeYear(rawYear)
            return buildUtcMillis(year, month, day, 12, 0, 0, "")
        }

        DMY_DATE_REGEX.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return 0L
            val month = m.groupValues[2].toIntOrNull() ?: return 0L
            val rawYear = m.groupValues[3].toIntOrNull() ?: return 0L
            val year = normalizeYear(rawYear)
            return buildUtcMillis(year, month, day, 12, 0, 0, "")
        }

        return 0L
    }

    private fun normalizeEpoch(value: Long): Long {
        if (value <= 0L) return 0L
        val ms = if (value > 1_000_000_000_000L) value else value * 1000L
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = ms
        val year = cal.get(Calendar.YEAR)
        return if (year in 1990..2100) ms else 0L
    }

    private fun normalizeYear(rawYear: Int): Int {
        return if (rawYear in 0..99) 2000 + rawYear else rawYear
    }

    private fun parseMonthName(rawMonth: String): Int? {
        val key = rawMonth.trim().lowercase(Locale("ru")).take(3)
        return when (key) {
            "янв", "jan" -> 1
            "фев", "feb" -> 2
            "мар", "mar" -> 3
            "апр", "apr" -> 4
            "май", "мая", "may" -> 5
            "июн", "jun" -> 6
            "июл", "jul" -> 7
            "авг", "aug" -> 8
            "сен", "sep" -> 9
            "окт", "oct" -> 10
            "ноя", "nov" -> 11
            "дек", "dec" -> 12
            else -> null
        }
    }

    private fun buildUtcMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
        tz: String
    ): Long {
        if (year !in 1990..2100 || month !in 1..12 || day !in 1..31) return 0L
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(year, month - 1, day, hour.coerceIn(0, 23), minute.coerceIn(0, 59), second.coerceIn(0, 59))
        var millis = cal.timeInMillis
        val offsetMs = parseTzOffsetMillis(tz)
        if (offsetMs != 0L) {
            millis -= offsetMs
        }
        return millis
    }

    private fun parseTzOffsetMillis(tz: String): Long {
        val clean = tz.trim()
        if (clean.isEmpty() || clean.equals("Z", ignoreCase = true) ||
            clean.equals("GMT", ignoreCase = true) || clean.equals("UTC", ignoreCase = true)
        ) {
            return 0L
        }
        val m = TZ_OFFSET_REGEX.matchEntire(clean) ?: return 0L
        val sign = if (m.groupValues[1] == "-") -1L else 1L
        val hours = m.groupValues[2].toLongOrNull() ?: return 0L
        val mins = m.groupValues[3].toLongOrNull() ?: return 0L
        return sign * ((hours * 60L + mins) * 60_000L)
    }

    private fun sortAndDeduplicate(items: List<TorrentItem>, preferredYear: String = ""): List<TorrentItem> {
        val cleanYear = preferredYear.trim().takeIf { it.length == 4 && it.all { ch -> ch.isDigit() } }.orEmpty()
        val seen = HashSet<String>()
        val deduped = items.filter { item ->
            val key = extractInfoHash(item.magnet).ifBlank {
                "${item.title.lowercase(Locale.US)}_${item.sizeBytes}"
            }
            seen.add(key)
        }
        val sorted = if (cleanYear.isNotEmpty()) {
            deduped.sortedWith(
                compareByDescending<TorrentItem> { it.seeds > 0 && it.title.contains(cleanYear) }
                    .thenByDescending { it.seeds }
                    .thenByDescending { it.sizeBytes }
            )
        } else {
            deduped.sortedWith(
                compareByDescending<TorrentItem> { it.seeds }
                    .thenByDescending { it.sizeBytes }
            )
        }
        return sorted.take(80)
    }

    private fun extractInfoHash(magnet: String): String {
        val m = Regex("btih:([a-zA-Z0-9]+)", RegexOption.IGNORE_CASE).find(magnet)
        return m?.groupValues?.get(1)?.lowercase(Locale.US).orEmpty()
    }

    private fun detectQuality(qualityInt: Int, title: String): String {
        if (qualityInt >= 2160) return "4K"
        if (qualityInt in 1000..1200) return "1080p"
        if (qualityInt in 700..800) return "720p"

        val t = title.lowercase(Locale.US)
        return when {
            t.contains("2160p") || t.contains("4k") || t.contains("uhd") -> "4K"
            t.contains("1080p") || t.contains("1080i") || t.contains("bdremux") -> "1080p"
            t.contains("720p") -> "720p"
            t.contains("bdrip") || t.contains("web-dl") || t.contains("webrip") -> "HD"
            else -> "SD"
        }
    }

    private fun detectHdr(title: String): Boolean {
        val t = title.lowercase(Locale.US)
        return t.contains("hdr") || t.contains("dolby vision") || Regex("\\bdv\\b").containsMatchIn(t)
    }

    private fun parseHumanSizeToBytes(text: String): Long {
        val clean = text.replace("&nbsp;", " ").replace('\u00A0', ' ').trim()
        val match = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(GB|MB|ГБ|МБ)", RegexOption.IGNORE_CASE).find(clean)
            ?: return 0L
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0L
        val unit = match.groupValues[2].uppercase(Locale.US)
        return when (unit) {
            "GB", "ГБ" -> (value * 1024.0 * 1024.0 * 1024.0).toLong()
            "MB", "МБ" -> (value * 1024.0 * 1024.0).toLong()
            else -> 0L
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun hostLabel(url: String): String {
        return url
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
    }

    companion object {
        private const val PROBE_QUERY = "Матрица"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 9; MIBOX4) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        @Volatile
        private var lastWorkingJacRedMirror: String = ""

        private val EPOCH_REGEX = Regex("^\\d{10,13}$")
        private val ISO_DATE_REGEX = Regex(
            "^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[T\\s](\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?(Z|[+-]\\d{2}:?\\d{2})?)?"
        )
        private val RFC_DATE_REGEX = Regex(
            "(?:[A-Za-z]{3},\\s*)?(\\d{1,2})\\s+([A-Za-z]{3,9})\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\s+([+-]\\d{4}|GMT|UTC))?)?"
        )
        private val HUMAN_DATE_REGEX = Regex(
            "(\\d{1,2})\\s+([А-Яа-яЁёA-Za-z]{3,12})\\.?\\s+(\\d{2,4})"
        )
        private val DMY_DATE_REGEX = Regex(
            "^(\\d{1,2})[./-](\\d{1,2})[./-](\\d{2,4})"
        )
        private val TZ_OFFSET_REGEX = Regex("^([+-])(\\d{2}):?(\\d{2})$")
    }
}
