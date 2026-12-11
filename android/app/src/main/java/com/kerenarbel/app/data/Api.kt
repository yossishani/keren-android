package com.kerenarbel.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.kerenarbel.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, message: String) : IOException(message)

/**
 * The Keren API over OkHttp. Offline browsing (owner: "an option for offline browsing") comes from OkHttp's disk
 * cache: every answer is kept (the API sends ETags and max-age), and when the network is down - or a request
 * fails - the same request is answered from the cache however old it is. So whatever was opened once opens offline.
 * Saved articles are also kept whole by the Library, independent of this cache.
 */
class Api(context: Context) {

    @OptIn(ExperimentalSerializationApi::class)
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    private val app = context.applicationContext
    val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(app.cacheDir, "api"), 60L * 1024 * 1024))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val base = BuildConfig.API_URL

    fun online(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** [fresh]: ask the server, never a cached copy (and fail if it cannot be reached) - for background checks. */
    private suspend fun <T> get(path: String, ser: KSerializer<T>, fresh: Boolean = false): Envelope<T> = withContext(Dispatchers.IO) {
        val url = base + path
        if (fresh) return@withContext json.decodeFromString(Envelope.serializer(ser), fetch(url, CacheControl.FORCE_NETWORK))
        val body = try {
            fetch(url, if (online()) null else CacheControl.FORCE_CACHE)
        } catch (e: IOException) {
            if (e is ApiException && e.status in 400..499) throw e
            fetch(url, CacheControl.FORCE_CACHE)       // the network failed: whatever copy we have
        }
        json.decodeFromString(Envelope.serializer(ser), body)
    }

    private fun fetch(url: String, cache: CacheControl?): String {
        val req = Request.Builder().url(url).apply { if (cache != null) cacheControl(cache) }.build()
        http.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (r.code == 504 && cache != null) throw IOException("offline and not kept: $url")
            if (!r.isSuccessful) {
                val msg = runCatching { json.parseToJsonElement(text).let { (it as JsonObject)["error"].toString() } }.getOrNull()
                throw ApiException(r.code, msg ?: "HTTP ${r.code}")
            }
            return text
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    suspend fun settings() = get("settings", Settings.serializer()).data
    suspend fun feed(limit: Int = 30) = get("feed?limit=$limit", ListSerializer(FeedEntry.serializer())).data
    suspend fun events(past: Boolean = false) = get("events" + if (past) "?past=1" else "", ListSerializer(Event.serializer())).data
    suspend fun articles() = get("articles?limit=100", ListSerializer(Article.serializer())).data
    suspend fun article(slug: String) = get("articles/" + enc(slug), Article.serializer()).data
    suspend fun shows() = get("podcasts", ListSerializer(Show.serializer())).data
    suspend fun show(id: String) = get("podcasts/" + enc(id), Show.serializer()).data
    suspend fun playlists() = get("playlists", ListSerializer(Playlist.serializer())).data
    suspend fun playlist(id: String) = get("playlists/" + enc(id), Playlist.serializer()).data
    suspend fun talks() = get("talks", ListSerializer(Talk.serializer())).data
    suspend fun messages(since: String? = null, fresh: Boolean = false) =
        get("messages?limit=50" + (since?.let { "&since=" + enc(it) } ?: ""), ListSerializer(Message.serializer()), fresh).data

    fun episodeOf(o: JsonObject): Episode = json.decodeFromJsonElement(Episode.serializer(), o)
    fun talkOf(o: JsonObject): Talk = json.decodeFromJsonElement(Talk.serializer(), o)
    fun articleOf(o: JsonObject): Article = json.decodeFromJsonElement(Article.serializer(), o)
    fun messageOf(o: JsonObject): Message = json.decodeFromJsonElement(Message.serializer(), o)
}
