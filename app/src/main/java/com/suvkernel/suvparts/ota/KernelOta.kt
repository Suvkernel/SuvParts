package com.suvkernel.suvparts.ota

import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Finds, downloads and flashes Suvkernel releases from GitHub */
object KernelOta {
    private const val REPO_API = "https://api.github.com/repos/Suvkernel/redwood-6.18-kernel"
    private const val LATEST_URL = "$REPO_API/releases/latest"
    /** How many past releases the changelog shows */
    private const val HISTORY_COUNT = 8
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_BYTES = 64 * 1024
    /** Where root unpacks the zip; app storage is not reachable by every flasher step */
    private const val WORK_DIR = "/data/local/tmp/suvparts-ota"
    /** AnyKernel3's update-binary: API version, output fd, zip */
    private const val AK3_API = 3
    private const val AK3_OUT_FD = 1

    data class Release(
        val tag: String,
        val title: String,
        val notes: String,
        val build: Int,
        val zipName: String,
        val zipUrl: String,
        val zipBytes: Long,
        val sha256Url: String?,
        val pageUrl: String,
    )

    /** Build number out of an asset name like Suvkernel-4.5-6.18.67-redwood-b107-2026….zip */
    private fun buildOf(name: String) = Regex("-b(\\d+)-").find(name)?.groupValues?.get(1)?.toIntOrNull()

    suspend fun latest(): Release = withContext(Dispatchers.IO) {
        parse(JSONObject(get(LATEST_URL).decodeToString())) ?: error("The latest release has no kernel zip")
    }

    /** A past release for the changelog; [build] is null when its zip has no build number */
    data class Entry(val build: Int?, val title: String, val notes: String, val publishedAt: String, val pageUrl: String)

    suspend fun history(): List<Entry> = withContext(Dispatchers.IO) {
        val arr = JSONArray(get("$REPO_API/releases?per_page=$HISTORY_COUNT").decodeToString())
        (0 until arr.length()).map { i ->
            val json = arr.getJSONObject(i)
            val assets = json.getJSONArray("assets")
            val zip = (0 until assets.length()).map { assets.getJSONObject(it).getString("name") }
                .firstOrNull { it.endsWith(".zip") && it.contains("redwood") }
            Entry(
                build = zip?.let(::buildOf),
                title = json.optString("name").ifEmpty { json.getString("tag_name") },
                notes = json.optString("body"),
                publishedAt = json.optString("published_at").take(DATE_CHARS),
                pageUrl = json.optString("html_url"),
            )
        }
    }

    /** "2026-12-09" out of an ISO time */
    private const val DATE_CHARS = 10

    private fun parse(json: JSONObject): Release? {
        val assets = json.getJSONArray("assets")
        var zip: JSONObject? = null
        var sha: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.getString("name")
            when {
                name.endsWith(".zip") && name.contains("redwood") -> zip = a
                name.endsWith(".zip.sha256") -> sha = a.getString("browser_download_url")
            }
        }
        val z = zip ?: return null
        val name = z.getString("name")
        return Release(
            tag = json.getString("tag_name"),
            title = json.optString("name").ifEmpty { json.getString("tag_name") },
            notes = json.optString("body"),
            build = buildOf(name) ?: error("No build number in $name"),
            zipName = name,
            zipUrl = z.getString("browser_download_url"),
            zipBytes = z.optLong("size"),
            sha256Url = sha,
            pageUrl = json.optString("html_url"),
        )
    }

    /** Downloads the zip into [dir], checking its SHA-256 when the release has one */
    suspend fun download(r: Release, dir: File, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val out = File(dir, r.zipName)
            val digest = MessageDigest.getInstance("SHA-256")
            val conn = open(r.zipUrl)
            try {
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.zipBytes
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
            } finally {
                conn.disconnect()
            }
            r.sha256Url?.let { url ->
                val want = get(url).decodeToString().trim().substringBefore(' ').lowercase()
                val got = digest.digest().joinToString("") { "%02x".format(it) }
                if (want != got) {
                    out.delete()
                    error("Download damaged: SHA-256 does not match")
                }
            }
            out
        }

    data class FlashResult(val ok: Boolean, val log: List<String>)

    /**
     * Flashes the zip with its own AnyKernel3 installer, as a recovery would.
     * The running kernel is copied first so it can be put back; without that
     * copy nothing is flashed.
     */
    suspend fun flash(zip: File, installedLabel: String): FlashResult {
        if (!KernelBackup.save(installedLabel)) {
            return FlashResult(false, listOf("Could not back up the running kernel, nothing was flashed"))
        }
        val z = SysFs.quote("$WORK_DIR/kernel.zip")
        val script = """
            rm -rf $WORK_DIR && mkdir -p $WORK_DIR && cp ${SysFs.quote(zip.absolutePath)} $z &&
            cd $WORK_DIR && unzip -qo $z -d $WORK_DIR &&
            sh META-INF/com/google/android/update-binary $AK3_API $AK3_OUT_FD $z 2>&1;
            rc=${'$'}?; cd /; rm -rf $WORK_DIR; [ ${'$'}rc -eq 0 ]
        """.trimIndent().replace("\n", " ")
        val r = RootShell.run(script)
        // AnyKernel3 prints its progress as "ui_print <text>" lines
        val log = r.out.map { it.removePrefix("ui_print").trim() }.filter { it.isNotEmpty() }
        return FlashResult(r.ok, listOf("Backed up the running kernel ($installedLabel)") + log)
    }

    suspend fun reboot() = RootShell.run("svc power reboot || reboot")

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

    private fun get(url: String): ByteArray {
        val c = open(url)
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }
}
