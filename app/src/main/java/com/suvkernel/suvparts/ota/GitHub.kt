package com.suvkernel.suvparts.ota

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** GitHub release lookups and checked downloads, shared by the kernel and app updates */
object GitHub {
    private const val API = "https://api.github.com/repos"
    const val ORG = "Suvkernel"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 64 * 1024

    fun repoApi(repo: String) = "$API/$ORG/$repo"

    /** A file attached to a release */
    data class Asset(val name: String, val url: String, val bytes: Long)

    fun assets(release: JSONObject): List<Asset> {
        val arr = release.getJSONArray("assets")
        return (0 until arr.length()).map { i ->
            val a = arr.getJSONObject(i)
            Asset(a.getString("name"), a.getString("browser_download_url"), a.optLong("size"))
        }
    }

    suspend fun json(url: String): JSONObject = withContext(Dispatchers.IO) { JSONObject(get(url).decodeToString()) }

    /**
     * Downloads [asset] to [out], checking it against [sha256Url] when the
     * release has one. A file that fails the check is deleted.
     */
    suspend fun download(asset: Asset, out: File, sha256Url: String?, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            out.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            val conn = open(asset.url)
            try {
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.bytes
                conn.inputStream.use { input ->
                    out.outputStream().use { output ->
                        val buf = ByteArray(BUFFER_BYTES)
                        var done = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
            } catch (e: Throwable) {
                out.delete()
                throw e
            } finally {
                conn.disconnect()
            }
            sha256Url?.let { url ->
                val want = get(url).decodeToString().trim().substringBefore(' ').lowercase()
                val got = digest.digest().joinToString("") { "%02x".format(it) }
                if (want != got) {
                    out.delete()
                    error("Download damaged: SHA-256 does not match")
                }
            }
            out
        }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "SuvParts")
        }.also {
            if (it.responseCode !in 200..299) {
                val code = it.responseCode
                it.disconnect()
                error("GitHub answered HTTP $code")
            }
        }

    fun get(url: String): ByteArray {
        val c = open(url)
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
