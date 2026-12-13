package com.kevin.personalmusic

import android.content.Context
import android.net.Uri
import android.os.Build
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Long,
    val artworkUrl: String,
    val contentSha256: String,
    val byteSize: Long,
    val favorite: Boolean,
    val artworkFile: String = "",
    val playCount: Int = 0,
    val skipCount: Int = 0,
    val lastPlayedAt: String = "",
    val tags: List<String> = emptyList(),
)

data class MusicPlaylist(val id: String, val name: String, val trackIds: List<String>, val kind: String)
data class MusicCollection(val id: String, val name: String, val sourceIds: Set<String>)
data class SmartPlaylistSummary(
    val id: String,
    val name: String,
    val count: Int,
    val rules: JSONObject = JSONObject().put("logic", "and").put("rules", JSONArray()),
    val pinned: Boolean = false,
)
data class LibrarySnapshot(val userId: String, val tracks: List<Track>, val playlists: List<MusicPlaylist>, val collections: List<MusicCollection> = emptyList())
data class PendingListeningEvent(val id: String, val trackId: String, val listenedMs: Long, val occurredAt: String, val eventType: String = "played")
data class ListeningSyncReport(val accepted: Set<String>, val rejected: Set<String>)

private fun JSONObject.nonNullString(name: String): String? {
    val value = opt(name) ?: return null
    if (value == JSONObject.NULL) return null
    return value.toString().trim().takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
}

class EncryptedCookieJar(context: Context) : CookieJar {
    private val secureStore = SecureStore(context)
    private val lock = Any()
    private var cookies: MutableList<Cookie> = decode(secureStore.read("cookies"))

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(lock) {
        this.cookies = decode(secureStore.read("cookies"))
        this.cookies.removeAll { current -> cookies.any { it.name == current.name && it.domain == current.domain && it.path == current.path } }
        this.cookies.addAll(cookies.filterNot { it.expiresAt < System.currentTimeMillis() })
        persist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(lock) {
        cookies = decode(secureStore.read("cookies"))
        cookies.removeAll { it.expiresAt < System.currentTimeMillis() }
        cookies.filter { it.matches(url) }.toList()
    }

    fun cookieHeader(url: HttpUrl): String = loadForRequest(url).joinToString("; ") { "${it.name}=${it.value}" }

    fun clear() = synchronized(lock) {
        cookies.clear()
        secureStore.remove("cookies")
    }

    private fun persist() {
        val json = JSONArray()
        cookies.forEach { cookie ->
            json.put(JSONObject().apply {
                put("name", cookie.name); put("value", cookie.value); put("domain", cookie.domain)
                put("path", cookie.path); put("expiresAt", cookie.expiresAt); put("secure", cookie.secure)
                put("httpOnly", cookie.httpOnly); put("hostOnly", cookie.hostOnly); put("persistent", cookie.persistent)
            })
        }
        secureStore.write("cookies", json.toString())
    }

    private fun decode(encoded: String?): MutableList<Cookie> {
        if (encoded.isNullOrBlank()) return mutableListOf()
        return try {
            val array = JSONArray(encoded)
            MutableList(array.length()) { index ->
                val value = array.getJSONObject(index)
                val builder = Cookie.Builder().name(value.getString("name")).value(value.getString("value"))
                if (value.optBoolean("hostOnly", false)) builder.hostOnlyDomain(value.getString("domain"))
                else builder.domain(value.getString("domain"))
                builder.path(value.optString("path", "/"))
                if (value.optBoolean("persistent", false)) builder.expiresAt(value.getLong("expiresAt"))
                if (value.optBoolean("secure", false)) builder.secure()
                if (value.optBoolean("httpOnly", false)) builder.httpOnly()
                builder.build()
            }
        } catch (_: Exception) { mutableListOf() }
    }
}

class ServerApi private constructor(context: Context, clientBuilder: OkHttpClient.Builder) {
    constructor(context: Context) : this(context, OkHttpClient.Builder())

    internal constructor(context: Context, configureClient: (OkHttpClient.Builder) -> Unit) : this(
        context,
        OkHttpClient.Builder().apply(configureClient),
    )

    private val preferences = context.getSharedPreferences("server_config", Context.MODE_PRIVATE)
    private val devicePreferences = context.getSharedPreferences("device_state", Context.MODE_PRIVATE)
    val cookieJar = EncryptedCookieJar(context)
    private val client = clientBuilder
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun serverUrl(): String = preferences.getString("base_url", "") ?: ""

    fun setServerUrl(value: String) {
        preferences.edit().putString("base_url", ServerEndpointPolicy.normalizeBaseUrl(value)).apply()
    }

    fun login(username: String, password: String): String {
        val body = JSONObject().put("username", username).put("password", password).toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("auth/login")).post(body).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Sign in failed. Check the server address and credentials.")
            return JSONObject(it.body?.string().orEmpty()).optString("user_id")
        }
    }

    fun logout() {
        try {
            val id = devicePreferences.getString("device_id", null)
            if (!id.isNullOrBlank()) client.newCall(Request.Builder().url(url("api/devices/${Uri.encode(id)}")).delete().build()).execute().close()
            client.newCall(Request.Builder().url(url("auth/logout")).post(ByteArray(0).toRequestBody()).build()).execute().close()
        } finally {
            devicePreferences.edit().remove("device_id").remove("account_id").apply()
            cookieJar.clear()
        }
    }

    fun registerDevice(accountId: String): String {
        val savedAccount = devicePreferences.getString("account_id", null)
        if (savedAccount != accountId) devicePreferences.edit().remove("device_id").apply()
        val name = "Android · ${Build.MODEL.take(90)}"
        val savedDevice = devicePreferences.getString("device_id", null).orEmpty()
        val payload = JSONObject().put("name", name)
        if (savedDevice.isNotBlank()) payload.put("device_id", savedDevice)
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/devices")).post(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not register this Android device.")
            val id = JSONObject(it.body?.string().orEmpty()).getJSONObject("device").getString("id")
            devicePreferences.edit().putString("device_id", id).putString("account_id", accountId).apply()
            return id
        }
    }

    fun savedAccountId(): String = devicePreferences.getString("account_id", "") ?: ""

    fun loadLibrary(): LibrarySnapshot {
        val response = client.newCall(Request.Builder().url(url("api/library")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load the library (${it.code}).")
            val payload = JSONObject(it.body?.string().orEmpty())
            val userId = payload.optJSONObject("context")?.nonNullString("user_id").orEmpty()
            val catalog = payload.optJSONObject("songs") ?: JSONObject()
            val tagsByTrack = payload.optJSONObject("track_tags") ?: JSONObject()
            val tracks = mutableListOf<Track>()
            val keys = catalog.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val item = catalog.optJSONObject(id) ?: continue
                tracks += Track(
                    id = id,
                    title = item.nonNullString("title_override") ?: item.nonNullString("title") ?: "Untitled",
                    artist = item.nonNullString("artist").orEmpty(),
                    album = item.nonNullString("album").orEmpty(),
                    durationSeconds = item.optLong("duration_seconds"),
                    artworkUrl = item.nonNullString("thumbnail_url").orEmpty(),
                    contentSha256 = item.nonNullString("content_sha256").orEmpty(),
                    byteSize = item.optLong("byte_size"),
                    favorite = item.optBoolean("favorite"),
                    playCount = item.optInt("play_count"),
                    skipCount = item.optInt("skip_count"),
                    lastPlayedAt = item.nonNullString("last_played_at").orEmpty(),
                    tags = tagsByTrack.optJSONArray(id)?.let { tags -> List(tags.length()) { tags.optString(it) } }.orEmpty(),
                )
            }
            val playlists = mutableListOf<MusicPlaylist>()
            listOf("local_playlists", "playlists").forEach { kind ->
                val group = payload.optJSONObject(kind) ?: return@forEach
                val ids = group.keys()
                while (ids.hasNext()) {
                    val id = ids.next()
                    val list = group.optJSONObject(id) ?: continue
                    val name = list.nonNullString("name") ?: id
                    val entries = list.optJSONArray("video_ids") ?: JSONArray()
                    playlists += MusicPlaylist(id, name, List(entries.length()) { entries.optString(it) }, if (kind == "local_playlists") "manual" else "imported")
                }
            }
            val collections = payload.optJSONArray("collections") ?: JSONArray()
            val scopes = List(collections.length()) { index ->
                val row = collections.optJSONObject(index) ?: JSONObject()
                val sources = row.optJSONArray("source_ids") ?: JSONArray()
                MusicCollection(
                    row.nonNullString("id").orEmpty(),
                    row.nonNullString("name") ?: "Untitled collection",
                    buildSet { repeat(sources.length()) { sourceIndex -> sources.optString(sourceIndex).takeIf(String::isNotBlank)?.let(::add) } },
                )
            }.filter { it.id.isNotBlank() }
            return LibrarySnapshot(userId, tracks.sortedBy { it.title.lowercase() }, playlists, scopes)
        }
    }

    fun loadStatistics(): JSONObject {
        val response = client.newCall(Request.Builder().url(url("api/stats")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load listening statistics (${it.code}).")
            return JSONObject(it.body?.string().orEmpty())
        }
    }

    fun loadStorageUsage(): StorageUsageSnapshot {
        val response = client.newCall(Request.Builder().url(url("api/storage")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load storage usage (${it.code}).")
            val account = JSONObject(it.body?.string().orEmpty()).optJSONObject("account")
                ?: throw IOException("The server returned no account storage summary.")
            val limit = if (account.isNull("limit_bytes")) null else account.optLong("limit_bytes")
            val remaining = if (account.isNull("remaining_bytes")) null else account.optLong("remaining_bytes")
            return StorageUsageSnapshot(account.optLong("attributed_bytes"), limit, remaining)
        }
    }

    fun loadStatisticsActivity(period: String): JSONObject {
        require(period in StatisticsPresentationModel.periods) { "Choose a supported listening period." }
        val response = client.newCall(Request.Builder().url(url("api/stats/activity?period=${Uri.encode(period)}")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load recorded activity (${it.code}).")
            return JSONObject(it.body?.string().orEmpty())
        }
    }

    fun loadHomePreferences(): JSONObject {
        val response = client.newCall(Request.Builder().url(url("api/preferences")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load Home preferences (${it.code}).")
            return JSONObject(it.body?.string().orEmpty())
        }
    }

    fun saveHomeSections(
        sections: List<String>,
        ruleChanges: Map<String, String?> = emptyMap(),
        shortcuts: List<String>? = null,
    ): JSONObject {
        val request = JSONObject().put("home_sections", JSONArray(sections))
        if (shortcuts != null) request.put("home_shortcuts", JSONArray(shortcuts))
        if (ruleChanges.isNotEmpty()) {
            val rules = JSONObject()
            ruleChanges.forEach { (sectionId, serializedRules) ->
                rules.put(sectionId, serializedRules?.let(::JSONObject) ?: JSONObject.NULL)
            }
            request.put("home_rules", rules)
        }
        val payload = request.toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/preferences")).put(payload).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not save Home preferences (${it.code}).")
            return JSONObject(it.body?.string().orEmpty())
        }
    }

    fun loadSmartPlaylists(): List<SmartPlaylistSummary> {
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load smart playlists (${it.code}).")
            val rows = JSONArray(it.body?.string().orEmpty())
            return List(rows.length()) { index ->
                val row = rows.optJSONObject(index) ?: JSONObject()
                SmartPlaylistSummary(
                    row.optString("id"), row.optString("name"), row.optInt("count"),
                    row.optJSONObject("rules") ?: JSONObject().put("logic", "and").put("rules", JSONArray()),
                    row.optBoolean("pinned"),
                )
            }
        }
    }

    fun queryLibraryTrackIds(rules: JSONObject): Set<String> {
        val body = rules.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/library/query")).post(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not apply library rules (${it.code}).")
            val rows = JSONArray(it.body?.string().orEmpty())
            return buildSet { repeat(rows.length()) { index -> rows.optJSONObject(index)?.nonNullString("video_id")?.let(::add) } }
        }
    }

    fun createSmartPlaylist(name: String, rules: JSONObject): String {
        val payload = JSONObject().put("name", name).put("rules", rules).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists")).post(payload).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not create smart playlist (${it.code}).")
            return JSONObject(it.body?.string().orEmpty()).getString("id")
        }
    }

    fun updateSmartPlaylist(playlistId: String, name: String, rules: JSONObject) {
        val payload = JSONObject().put("name", name).put("rules", rules).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists/${Uri.encode(playlistId)}")).patch(payload).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not update smart playlist (${it.code}).") }
    }

    fun setSmartPlaylistPinned(playlistId: String, pinned: Boolean) {
        val payload = JSONObject().put("pinned", pinned).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists/${Uri.encode(playlistId)}")).patch(payload).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not update smart playlist (${it.code}).") }
    }

    fun deleteSmartPlaylist(playlistId: String) {
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists/${Uri.encode(playlistId)}")).delete().build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not delete smart playlist (${it.code}).") }
    }

    fun loadSmartPlaylistTrackIds(playlistId: String): List<String> {
        val response = client.newCall(Request.Builder().url(url("api/smart-playlists/${Uri.encode(playlistId)}/tracks")).header("Accept", "application/json").build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not load smart playlist tracks (${it.code}).")
            val rows = JSONArray(it.body?.string().orEmpty())
            return buildList { repeat(rows.length()) { index -> rows.optJSONObject(index)?.nonNullString("video_id")?.let(::add) } }
        }
    }

    fun setFavorite(trackId: String, favorite: Boolean) {
        val body = JSONObject().put("favorite", favorite).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/songs/${Uri.encode(trackId)}/favorite")).patch(body).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not update favorite (${it.code}).") }
    }

    fun removeTrackFromLibrary(trackId: String): Int {
        val body = JSONObject()
            .put("video_ids", JSONArray().put(trackId))
            .put("mode", "library_only")
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/songs/remove")).post(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not remove track from library (${it.code}).")
            return JSONObject(it.body?.string().orEmpty()).optInt("removed", 0)
        }
    }

    fun setTrackTags(trackId: String, tags: List<String>): List<String> {
        val body = JSONObject().put("tags", JSONArray(tags)).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/songs/${Uri.encode(trackId)}/tags")).put(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not save personal tags (${it.code}).")
            val saved = JSONObject(it.body?.string().orEmpty()).optJSONArray("tags") ?: JSONArray()
            return List(saved.length()) { index -> saved.optString(index) }
        }
    }

    fun replaceTrackTags(trackIds: List<String>, tags: List<String>): Set<String> {
        val body = JSONObject()
            .put("video_ids", JSONArray(trackIds))
            .put("tags", JSONArray(tags))
            .put("mode", "replace")
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/songs/tags/bulk")).put(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not save tags (${it.code}).")
            val saved = JSONObject(it.body?.string().orEmpty()).optJSONArray("video_ids") ?: JSONArray()
            return buildSet { repeat(saved.length()) { index -> add(saved.optString(index)) } }
        }
    }

    fun addTracksToPlaylist(playlistId: String, trackIds: List<String>) {
        val body = JSONObject().put("video_ids", JSONArray(trackIds)).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/local-playlists/${Uri.encode(playlistId)}/tracks")).post(body).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not add the track to the playlist (${it.code}).") }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) = addTracksToPlaylist(playlistId, listOf(trackId))

    fun createManualPlaylist(name: String): String {
        val body = JSONObject().put("name", name).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/local-playlists")).post(body).build()).execute()
        response.use {
            if (!it.isSuccessful) throw IOException("Could not create playlist (${it.code}).")
            return JSONObject(it.body?.string().orEmpty()).getString("id")
        }
    }

    fun removeTracksFromPlaylist(playlistId: String, trackIds: List<String>) {
        val body = JSONObject().put("video_ids", JSONArray(trackIds)).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/local-playlists/${Uri.encode(playlistId)}/tracks")).delete(body).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not remove playlist tracks (${it.code}).") }
    }

    fun reorderManualPlaylist(playlistId: String, trackIds: List<String>) {
        val body = JSONObject().put("video_ids", JSONArray(trackIds)).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/local-playlists/${Uri.encode(playlistId)}/reorder")).post(body).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not reorder playlist (${it.code}).") }
    }

    fun renameManualPlaylist(playlistId: String, name: String) {
        val body = JSONObject().put("name", name).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = client.newCall(Request.Builder().url(url("api/local-playlists/${Uri.encode(playlistId)}")).patch(body).build()).execute()
        response.use { if (!it.isSuccessful) throw IOException("Could not rename playlist (${it.code}).") }
    }

    fun audioUrl(trackId: String): String = url("library/song/${Uri.encode(trackId)}")

    fun artworkUrl(path: String): String {
        return ServerEndpointPolicy.resolveSameOriginHttps(serverUrl(), path).orEmpty()
    }

    fun artworkBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        val target = artworkUrl(path).toHttpUrlOrNull() ?: throw IOException("The server returned an invalid artwork address.")
        val base = serverUrl().toHttpUrlOrNull() ?: throw IOException("Configure the HTTPS server before downloading artwork.")
        if (target.scheme != "https" || target.host != base.host || target.port != base.port || target.username.isNotEmpty() || target.password.isNotEmpty()) {
            throw IOException("Artwork must come from the configured HTTPS server.")
        }
        client.newCall(Request.Builder().url(target).build()).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("Artwork download failed (${response.code}).")
            val body = response.body ?: return null
            if (body.contentLength() > 8L * 1024 * 1024) throw IOException("Artwork exceeds the 8 MB device cache limit.")
            if (!response.header("Content-Type").orEmpty().startsWith("image/")) return null
            val output = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > 8 * 1024 * 1024) throw IOException("Artwork exceeds the 8 MB device cache limit.")
                    output.write(buffer, 0, count)
                }
            }
            return output.toByteArray()
        }
    }

    fun syncListeningEvents(events: List<PendingListeningEvent>): ListeningSyncReport {
        if (events.isEmpty()) return ListeningSyncReport(emptySet(), emptySet())
        val payload = JSONObject().put("events", JSONArray().apply {
            events.take(500).forEach { event ->
                put(JSONObject(listeningEventPayload(event)))
            }
        }).toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        client.newCall(Request.Builder().url(url("api/listening-events")).post(payload).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Listening history sync failed (${response.code}).")
            val payload = JSONObject(response.body?.string().orEmpty())
            val accepted = payload.optJSONArray("accepted") ?: JSONArray()
            val rejected = payload.optJSONArray("rejected") ?: JSONArray()
            return ListeningSyncReport(
                accepted = buildSet { repeat(accepted.length()) { add(accepted.optString(it)) } },
                rejected = buildSet { repeat(rejected.length()) { add(rejected.optString(it)) } }
            )
        }
    }

    fun downloadTrack(track: Track, partFile: File, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        ResumableDownload.fetch(client, audioUrl(track.id), partFile, track.byteSize, onProgress)
    }

    fun cookieHeaderFor(url: String): String = cookieJar.cookieHeader(url.toHttpUrl())

    fun mediaRequestHeadersFor(url: String): Map<String, String> {
        val base = serverUrl().toHttpUrlOrNull() ?: return emptyMap()
        val target = url.toHttpUrlOrNull() ?: return emptyMap()
        if (target.scheme != "https" || target.host != base.host || target.port != base.port ||
            target.username.isNotEmpty() || target.password.isNotEmpty() || target.encodedFragment != null
        ) return emptyMap()
        val cookie = cookieJar.cookieHeader(target)
        return if (cookie.isBlank()) emptyMap() else mapOf("Cookie" to cookie)
    }

    private fun url(path: String): String = "${serverUrl().trimEnd('/')}/$path"
}

/** Shared construction seam so instrumentation can trust only its disposable HTTPS certificate. */
internal object ServerApiProvider {
    @Volatile private var testClientConfigurer: ((OkHttpClient.Builder) -> Unit)? = null

    fun create(context: Context): ServerApi {
        val configure = testClientConfigurer ?: return ServerApi(context)
        return ServerApi(context, configure)
    }

    internal fun useTestClientConfigurer(configure: ((OkHttpClient.Builder) -> Unit)?) {
        testClientConfigurer = configure
    }
}

/** Validates the server origin and keeps authenticated media URLs on that HTTPS origin. */
internal object ServerEndpointPolicy {
    fun normalizeBaseUrl(value: String): String {
        val normalized = value.trim().trimEnd('/')
        val parsed = normalized.toHttpUrlOrNull() ?: throw IOException("Enter a valid HTTPS server URL.")
        if (parsed.scheme != "https" || parsed.host.isBlank()) throw IOException("The server address must use HTTPS.")
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty() || parsed.encodedPath != "/" || parsed.encodedQuery != null || parsed.encodedFragment != null) {
            throw IOException("Enter only the HTTPS server address, without credentials, paths, or query parameters.")
        }
        return normalized
    }

    fun resolveSameOriginHttps(baseUrl: String, path: String): String? {
        if (path.isBlank()) return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val target = if (path.startsWith("/")) base.resolve(path) else path.toHttpUrlOrNull() ?: base.resolve(path)
        if (target == null || target.scheme != "https" || target.host != base.host || target.port != base.port) return null
        if (target.username.isNotEmpty() || target.password.isNotEmpty() || target.encodedFragment != null) return null
        return target.toString()
    }
}
