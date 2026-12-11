package com.suvkernel.suvparts.ota

import com.suvkernel.suvparts.data.Nodes
import android.content.Context
import android.content.pm.PackageManager
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.root.RootShell
import java.io.File

/** Finds, downloads and installs SuvParts releases from GitHub */
object AppOta {
    private val LATEST_URL = "${GitHub.repoApi("SuvParts")}/releases/latest"
    /** pm cannot read the app's own cache; root copies the APK here first */
    private val STAGE get() = "${Nodes.ROOT_TMP_DIR}/suvparts-update.apk"

    data class Release(
        val version: String,
        val title: String,
        val notes: String,
        val apk: GitHub.Asset,
        val sha256Url: String?,
    )

    suspend fun latest(): Release {
        val json = GitHub.json(LATEST_URL)
        val assets = GitHub.assets(json)
        val apk = assets.firstOrNull { it.name.endsWith(".apk") } ?: error("The latest release has no APK")
        return Release(
            version = json.getString("tag_name").removePrefix("v"),
            title = json.optString("name").ifEmpty { json.getString("tag_name") },
            notes = json.optString("body"),
            apk = apk,
            sha256Url = assets.firstOrNull { it.name == "${apk.name}.sha256" }?.url,
        )
    }

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Compares dotted versions number by number: 1.10 is newer than 1.9 */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val b = installed.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    suspend fun download(r: Release, dir: File, onProgress: (Float) -> Unit): File {
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        return GitHub.download(r.apk, File(dir, r.apk.name), r.sha256Url, onProgress)
    }

    /**
     * True when [apk] is SuvParts signed with the same key as this copy.
     * Android would refuse anything else, but checking first gives a clear
     * message instead of a pm error.
     */
    fun sameSigner(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val update = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        if (update.packageName != context.packageName) return false
        val mine = pm.getPackageInfo(context.packageName, flags).signingInfo?.apkContentsSigners ?: return false
        val theirs = update.signingInfo?.apkContentsSigners ?: return false
        return mine.map { it.toCharsString() }.toSet() == theirs.map { it.toCharsString() }.toSet()
    }

    /**
     * Installs [apk] over this app with root and opens it again. Android stops
     * this process during the install, so on success this call does not return;
     * a returned result is always a failure, with pm's message.
     */
    suspend fun install(context: Context, apk: File): RootShell.Result {
        val activity = "${context.packageName}/.ui.MainActivity"
        val script = "mkdir -p ${Nodes.ROOT_TMP_DIR} && cp ${SysFs.quote(apk.absolutePath)} $STAGE && chmod 644 $STAGE && " +
            "pm install -r $STAGE 2>&1; rc=\$?; rm -f $STAGE; " +
            "[ \$rc -eq 0 ] && am start -n $activity >/dev/null 2>&1; [ \$rc -eq 0 ]"
        return RootShell.run(script)
    }
}
