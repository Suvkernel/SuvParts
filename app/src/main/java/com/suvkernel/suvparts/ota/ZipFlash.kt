package com.suvkernel.suvparts.ota

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

/**
 * A kernel zip the user picks: Suvkernel or any other AnyKernel3 zip. It is
 * copied into the app, checked to be an AnyKernel3 installer, and read for the
 * kernel name and the devices it is made for; flashing then goes through
 * [KernelOta.flash], which backs up the running kernel first.
 */
object ZipFlash {
    private const val UPDATE_BINARY = "META-INF/com/google/android/update-binary"
    private const val AK3_SCRIPT = "anykernel.sh"
    /** Bigger than any boot image zip; stops a wrong pick from filling the app's storage */
    private const val MAX_ZIP_BYTES = 256L * 1024 * 1024
    private const val COPY_NAME = "picked.zip"

    private val KERNEL_STRING = Regex("""^\s*kernel\.string=(.*)$""")
    private val DEVICE_NAME = Regex("""^\s*device\.name\d+=(.*)$""")
    private val DEVICE_CHECK = Regex("""^\s*do\.devicecheck=(\d)""")

    data class Info(
        val file: File,
        val name: String,
        val bytes: Long,
        /** AnyKernel3's kernel.string, like "Suvkernel by ..."; null when it sets none */
        val kernel: String?,
        val devices: List<String>,
        val deviceCheck: Boolean,
    ) {
        val suvkernel get() = listOfNotNull(name, kernel).any { it.contains("suvkernel", ignoreCase = true) }
        /** False only when the zip names devices and this phone is not one of them */
        val fitsPhone get() = devices.isEmpty() || devices.any { it.equals(Build.DEVICE, ignoreCase = true) }
    }

    class NotAnyKernel(message: String) : Exception(message)

    suspend fun read(context: Context, uri: Uri, dir: File): Info = withContext(Dispatchers.IO) {
        val name = displayName(context, uri) ?: "kernel.zip"
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val copy = File(dir, COPY_NAME)
        val input = context.contentResolver.openInputStream(uri) ?: throw NotAnyKernel("Could not open $name")
        input.use { src ->
            copy.outputStream().use { dst ->
                val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_ZIP_BYTES) {
                        copy.delete()
                        throw NotAnyKernel("$name is over ${MAX_ZIP_BYTES / (1024 * 1024)} MB, too big for a kernel zip")
                    }
                    dst.write(buf, 0, n)
                }
            }
        }
        try {
            ZipFile(copy).use { zip ->
                if (zip.getEntry(UPDATE_BINARY) == null || zip.getEntry(AK3_SCRIPT) == null) {
                    throw NotAnyKernel("$name is not an AnyKernel3 zip: it has no update-binary or anykernel.sh")
                }
                val script = zip.getInputStream(zip.getEntry(AK3_SCRIPT)).bufferedReader().readLines()
                Info(
                    file = copy, name = name, bytes = copy.length(),
                    kernel = script.firstNotNullOfOrNull { KERNEL_STRING.find(it)?.groupValues?.get(1)?.trim() }
                        ?.takeIf { it.isNotEmpty() },
                    devices = script.mapNotNull { DEVICE_NAME.find(it)?.groupValues?.get(1)?.trim() }.filter { it.isNotEmpty() },
                    deviceCheck = script.firstNotNullOfOrNull { DEVICE_CHECK.find(it)?.groupValues?.get(1) } == "1",
                )
            }
        } catch (e: java.util.zip.ZipException) {
            copy.delete()
            throw NotAnyKernel("$name is not a zip file")
        } catch (e: NotAnyKernel) {
            copy.delete()
            throw e
        }
    }

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
