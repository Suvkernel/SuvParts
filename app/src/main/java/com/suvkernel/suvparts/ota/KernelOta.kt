package com.suvkernel.suvparts.ota

import com.suvkernel.suvparts.data.Detect
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Finds, downloads and flashes Suvkernel releases from GitHub */
object KernelOta {
    /**
     * Releases of the line the running kernel moves on to: 7.3 stays on 7.3,
     * and 6.18, which is no longer built, is offered 7.3. A 7.3 phone is never
     * offered 6.18.
     */
    private suspend fun target(): Pair<Detect.Line, Detect.Line> = Detect.line().let { it to it.next }
    /** How many past releases the changelog shows */
    private const val HISTORY_COUNT = 8
    /** Where root unpacks the zip; app storage is not reachable by every flasher step */
    private val WORK_DIR get() = "${Nodes.ROOT_TMP_DIR}/suvparts-ota"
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
        /** The release is on another kernel line than the running one (6.18 to 7.3) */
        val from: Detect.Line? = null,
        val to: Detect.Line? = null,
    ) {
        /** Build numbers of two lines can't be compared: moving to the newer line is always an update */
        val crossLine get() = from != null && to != null && from != to
    }

    /** Build number out of an asset name like Suvkernel-4.9-7.3.5-redwood-b83-2026….zip */
    private fun buildOf(name: String) = Regex("-b(\\d+)-").find(name)?.groupValues?.get(1)?.toIntOrNull()

    suspend fun latest(): Release = withContext(Dispatchers.IO) {
        val (from, to) = target()
        (parse(GitHub.json("${GitHub.repoApi(to.repo)}/releases/latest")) ?: error("The latest release has no kernel zip"))
            .copy(from = from, to = to)
    }

    /**
     * A past release for the changelog; [build] is null when its zip has no
     * build number. [crossLine] is set for releases of the line a 6.18 phone
     * would move to, all of which are newer than what it runs.
     */
    data class Entry(val build: Int?, val title: String, val notes: String, val publishedAt: String, val pageUrl: String,
                     val crossLine: Boolean = false)

    suspend fun history(): List<Entry> = withContext(Dispatchers.IO) {
        val (from, to) = target()
        val arr = JSONArray(GitHub.get("${GitHub.repoApi(to.repo)}/releases?per_page=$HISTORY_COUNT").decodeToString())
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
                crossLine = from != to,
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
    suspend fun download(r: Release, dir: File, onProgress: (Float) -> Unit): File {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        return GitHub.download(GitHub.Asset(r.zipName, r.zipUrl, r.zipBytes), File(dir, r.zipName), r.sha256Url, onProgress)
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
}
