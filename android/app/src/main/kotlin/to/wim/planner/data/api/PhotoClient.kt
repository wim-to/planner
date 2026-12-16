package to.wim.planner.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import to.wim.planner.data.model.Profile
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fetches the main Google account's profile photo from Google's image server ([Profile]); no
 * sign-in is sent. Only https addresses on *.googleusercontent.com, at most [Profile.MAX_BYTES].
 */
class PhotoClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build(),
) {
    /** The image's bytes, or null when the address is not allowed or Google did not send it. */
    suspend fun get(url: String): ByteArray? {
        if (!Profile.isGooglePhoto(url)) return null
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val body = r.body
                    if (body.contentLength() > Profile.MAX_BYTES) return@use null
                    val bytes = body.byteStream().readNBytesCompat(Profile.MAX_BYTES + 1)
                    bytes.takeIf { it.isNotEmpty() && it.size <= Profile.MAX_BYTES }
                }
            } catch (_: IOException) {
                null
            }
        }
    }
}

/** Reads at most [max] bytes (InputStream.readNBytes needs Android 13). */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buf, 0, minOf(buf.size, max - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
