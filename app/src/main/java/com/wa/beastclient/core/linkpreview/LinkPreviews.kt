package com.wa.beastclient.core.linkpreview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import android.util.Base64
import android.util.Log
import android.util.LruCache
import android.util.Patterns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URL
import java.nio.charset.Charset

/** A link card shown above a message's text. [thumbJpeg] is a small inline JPEG, or null. */
class LinkPreviewData(
    val url: String,
    val title: String,
    val description: String,
    val thumbJpeg: ByteArray?
) {
    val host: String
        get() = runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("")

    /** JSON handed to the Rust bridge when sending (see `parse_outgoing_link_preview`). */
    fun toBridgeJson(): String = JSONObject()
        .put("url", url)
        .put("title", title)
        .put("description", description)
        .put("thumbB64", thumbJpeg?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: "")
        .toString()
}

/** Saves preview thumbnails as small files so the message table only keeps a path. */
object LinkPreviewStore {
    private const val DIR = "link_previews"

    fun saveThumb(context: Context, messageId: String, jpeg: ByteArray?): String {
        if (jpeg == null || jpeg.isEmpty() || messageId.isBlank()) return ""
        return runCatching {
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val safeName = messageId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(96)
            val file = File(dir, "$safeName.jpg")
            file.writeBytes(jpeg)
            file.absolutePath
        }.getOrDefault("")
    }

    /** Reads the `linkPreview` object the Rust bridge adds to incoming message events. */
    fun fromBridgeJson(json: JSONObject?): LinkPreviewData? {
        if (json == null) return null
        val url = json.optString("url").trim()
        val title = json.optString("title").trim()
        val description = json.optString("description").trim()
        if (url.isBlank() || (title.isBlank() && description.isBlank())) return null
        val thumb = json.optString("thumbB64").takeIf { it.isNotBlank() }?.let {
            runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull()
        }
        return LinkPreviewData(url, title, description, thumb)
    }
}

/**
 * Builds a link card for a link the user typed, by reading the page's title,
 * description and image (Open Graph tags). It talks only to the linked website,
 * never to WhatsApp, and only runs for links in your own message box.
 */
object LinkPreviewFetcher {
    private const val TIMEOUT_MS = 6_000
    private const val TAG = "WuppLinkPreview"
    // Some pages (YouTube, news sites) put megabytes of inline script before their
    // preview tags, so allow a large page but stop reading as soon as </head> arrives.
    private const val MAX_HTML_BYTES = 3 * 1024 * 1024
    private const val FAILURE_RETRY_MS = 60_000L
    private const val MAX_IMAGE_BYTES = 3 * 1024 * 1024
    private const val THUMB_MAX_SIDE = 192
    private const val THUMB_MAX_BYTES = 60 * 1024
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"

    private class CacheEntry(val data: LinkPreviewData?, val at: Long = System.currentTimeMillis())
    private val cache = LruCache<String, CacheEntry>(48)

    /** First web link in [text], with `https://` added when the user left the scheme off. */
    fun firstUrl(text: String): String? {
        val m = Patterns.WEB_URL.matcher(text)
        while (m.find()) {
            val raw = m.group().trimEnd('.', ',', ')', '!', '?', ':', ';')
            // Skip e-mail addresses and bare words like "file.txt" without a real host.
            if (m.start() > 0 && text[m.start() - 1] == '@') continue
            val withScheme = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
                raw
            } else if (raw.contains("://")) {
                continue
            } else {
                "https://$raw"
            }
            val host = runCatching { URL(withScheme).host }.getOrNull().orEmpty()
            if (host.contains('.')) return withScheme
        }
        return null
    }

    suspend fun fetch(url: String): LinkPreviewData? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { hit ->
            // Keep good previews; retry a failed link after a minute (it may have been a blip).
            if (hit.data != null || System.currentTimeMillis() - hit.at < FAILURE_RETRY_MS) {
                return@withContext hit.data
            }
        }
        val result = runCatching { fetchUncached(url) }
            .onFailure { Log.i(TAG, "preview failed for ${hostOf(url)}: ${it.javaClass.simpleName}") }
            .getOrNull()
        cache.put(url, CacheEntry(result))
        result
    }

    private val youTubeHosts = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"
    )

    private fun fetchUncached(url: String): LinkPreviewData? {
        // YouTube answers plain page requests from apps with a Google "unusual traffic"
        // block (HTTP 429), so use its public oEmbed endpoint, which is made for this.
        if (hostOf(url).lowercase() in youTubeHosts) {
            fetchYouTubeOEmbed(url)?.let { return it }
        }
        val (finalUrl, html) = download(url, MAX_HTML_BYTES, acceptHtml = true) ?: run {
            Log.i(TAG, "no page for ${hostOf(url)}")
            return null
        }
        val page = String(html.bytes, html.charset)
        val meta = parseMeta(page)
        val title = clean(
            meta["og:title"] ?: meta["twitter:title"] ?: meta["title"]
                ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(page)?.groupValues?.get(1)
        ).take(200)
        val description = clean(
            meta["og:description"] ?: meta["twitter:description"] ?: meta["description"]
        ).take(300)
        if (title.isBlank() && description.isBlank()) {
            Log.i(TAG, "no title tags for ${hostOf(url)} (read ${html.bytes.size} bytes)")
            return null
        }
        val imageUrl = (meta["og:image"] ?: meta["og:image:url"] ?: meta["twitter:image"])
            ?.let { runCatching { URL(URL(finalUrl), it.trim()).toString() }.getOrNull() }
        val thumb = imageUrl?.let { loadThumb(it) }
        return LinkPreviewData(url, title, description, thumb)
    }

    private fun fetchYouTubeOEmbed(url: String): LinkPreviewData? {
        val endpoint = "https://www.youtube.com/oembed?format=json&url=" +
            java.net.URLEncoder.encode(url, "UTF-8")
        val (_, body) = download(endpoint, 64 * 1024, acceptHtml = false, acceptJson = true) ?: run {
            Log.i(TAG, "no oEmbed for ${hostOf(url)}")
            return null
        }
        val json = runCatching { JSONObject(String(body.bytes, body.charset)) }.getOrNull() ?: return null
        val title = clean(json.optString("title")).take(200)
        if (title.isBlank()) return null
        val channel = clean(json.optString("author_name")).take(120)
        val thumb = json.optString("thumbnail_url").takeIf { it.startsWith("https://") }?.let { loadThumb(it) }
        return LinkPreviewData(url, title, channel, thumb)
    }

    private class Body(val bytes: ByteArray, val charset: Charset)

    private fun download(
        start: String,
        maxBytes: Int,
        acceptHtml: Boolean,
        acceptJson: Boolean = false
    ): Pair<String, Body>? {
        var current = start
        repeat(5) {
            val u = URL(current)
            if (u.protocol != "http" && u.protocol != "https") return null
            val acceptHeader = when {
                acceptHtml -> "text/html,application/xhtml+xml"
                acceptJson -> "application/json"
                else -> "image/*"
            }
            val request = okhttp3.Request.Builder()
                .url(current)
                .header("User-Agent", USER_AGENT)
                .header("Accept", acceptHeader)
                .build()
            com.wa.beastclient.core.network.WuppHttpClient.linkPreviewClient
                .newCall(request)
                .execute()
                .use { response ->
                    val code = response.code
                    if (code in 300..399) {
                        val loc = response.header("Location") ?: return null
                        current = URL(u, loc).toString()
                        return@repeat
                    }
                    if (code !in 200..299) {
                        Log.i(TAG, "HTTP $code from ${u.host}")
                        return null
                    }
                    val type = response.header("Content-Type").orEmpty().lowercase()
                    if (acceptHtml && type.isNotEmpty() && !type.contains("html")) {
                        Log.i(TAG, "not a web page (${type.substringBefore(';')}) from ${u.host}")
                        return null
                    }
                    if (acceptJson && type.isNotEmpty() && !type.contains("json")) return null
                    if (!acceptHtml && !acceptJson && type.isNotEmpty() && !type.startsWith("image/")) return null
                    val charset = Regex("charset=([\\w-]+)").find(type)?.groupValues?.get(1)
                        ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
                    val bytes = response.body.byteStream().use {
                        readCapped(it, maxBytes, allowTruncate = acceptHtml)
                    } ?: return null
                    return current to Body(bytes, charset)
                }
        }
        return null
    }

    /**
     * Reads up to [max] bytes. For HTML ([allowTruncate]) it stops early once the
     * page's </head> has arrived, since preview tags live there; images must fit whole.
     */
    private fun readCapped(input: InputStream, max: Int, allowTruncate: Boolean): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        val headEnd = "</head>".toByteArray()
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) {
                if (!allowTruncate) return null
                out.write(buf, 0, max - out.size())
                break
            }
            out.write(buf, 0, n)
            if (allowTruncate && containsIgnoreCase(buf, n, headEnd)) break
        }
        return out.toByteArray()
    }

    private fun containsIgnoreCase(buf: ByteArray, len: Int, needle: ByteArray): Boolean {
        outer@ for (i in 0..(len - needle.size)) {
            for (j in needle.indices) {
                val b = buf[i + j].toInt().toChar().lowercaseChar()
                if (b != needle[j].toInt().toChar()) continue@outer
            }
            return true
        }
        return false
    }

    private fun hostOf(url: String): String = runCatching { URL(url).host }.getOrDefault("?")

    private fun parseMeta(page: String): Map<String, String> {
        val result = HashMap<String, String>()
        val attr = Regex("([A-Za-z_:-]+)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')")
        Regex("<meta\\s[^>]*>", RegexOption.IGNORE_CASE).findAll(page).forEach { tag ->
            val attrs = HashMap<String, String>()
            attr.findAll(tag.value).forEach { a ->
                attrs[a.groupValues[1].lowercase()] = a.groupValues[3].ifEmpty { a.groupValues[4] }
            }
            val key = (attrs["property"] ?: attrs["name"])?.lowercase() ?: return@forEach
            val content = attrs["content"] ?: return@forEach
            if (content.isNotBlank()) result.putIfAbsent(key, content)
        }
        return result
    }

    private fun clean(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun loadThumb(imageUrl: String): ByteArray? = runCatching {
        val (_, body) = download(imageUrl, MAX_IMAGE_BYTES, acceptHtml = false) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(body.bytes, 0, body.bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= THUMB_MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            body.bytes, 0, body.bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        val scale = THUMB_MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        val bmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        var quality = 75
        var jpeg: ByteArray
        do {
            jpeg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            quality -= 15
        } while (jpeg.size > THUMB_MAX_BYTES && quality >= 30)
        bmp.recycle()
        jpeg.takeIf { it.size <= THUMB_MAX_BYTES }
    }.getOrNull()
}

/** Copies a preview onto a message row, saving its thumbnail as a file. */
fun com.wa.beastclient.data.db.MessageEntity.withLinkPreview(
    context: Context,
    preview: LinkPreviewData?
): com.wa.beastclient.data.db.MessageEntity {
    if (preview == null) return this
    return copy(
        linkUrl = preview.url,
        linkTitle = preview.title,
        linkDescription = preview.description,
        linkThumbPath = LinkPreviewStore.saveThumb(context, id, preview.thumbJpeg)
    )
}
