package com.suvkernel.suvparts.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable

/**
 * One long-lived root shell, so a once-a-second refresh does not start a new
 * root process (and a KernelSU/Magisk log entry) every time.
 *
 * On a ROM that ships SuvParts, the shell comes from suvpartsd, a helper init
 * starts as root, through /dev/socket/suvparts; there is no `su` there. On a
 * rooted phone it comes from `su`. The commands are the same either way.
 */
object RootShell {
    /** Printed after each command with its exit status, to find where its output ends */
    private const val END_MARKER = "__SUVPARTS_END__"
    /** The socket init makes for suvpartsd, under /dev/socket */
    private const val HELPER_SOCKET = "suvparts"

    /** True when the ROM's suvpartsd helper answers; then it is used instead of `su` */
    val viaHelper: Boolean by lazy { openHelper()?.let { it.close(); true } ?: false }

    private fun openHelper(): LocalSocket? = runCatching {
        LocalSocket().apply { connect(LocalSocketAddress(HELPER_SOCKET, LocalSocketAddress.Namespace.RESERVED)) }
    }.getOrNull()

    data class Result(val code: Int, val out: List<String>) {
        val ok get() = code == 0
        val text get() = out.joinToString("\n")
    }

    private val lock = Mutex()
    /** The `su` process, or null when the shell is the helper's */
    private var process: Process? = null
    /** Whatever the shell runs over, to close it */
    private var link: Closeable? = null
    private var input: BufferedWriter? = null
    private var output: BufferedReader? = null

    suspend fun run(command: String): Result = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching { exec(command) }.getOrElse {
                close()
                Result(-1, listOf(it.message ?: "root shell failed"))
            }
        }
    }

    /** True when this app has a root shell: `su` granted, or the ROM's helper */
    suspend fun isGranted(): Boolean = run("id -u").let { it.ok && it.text.trim() == "0" }

    private fun exec(command: String): Result {
        if (input == null || process?.isAlive == false) start()
        val shell = process
        val writer = input ?: error("no shell")
        val reader = output ?: error("no shell")
        writer.write("$command\n")
        writer.write("echo \"$END_MARKER \$?\"\n")
        writer.flush()

        val lines = mutableListOf<String>()
        while (true) {
            val line = reader.readLine() ?: run {
                // The shell died: su was denied or killed, or the helper hung up
                close()
                return Result(shell?.takeUnless { it.isAlive }?.exitValue() ?: -1, lines)
            }
            if (line.startsWith(END_MARKER)) {
                val code = line.removePrefix(END_MARKER).trim().toIntOrNull() ?: -1
                return Result(code, lines)
            }
            lines += line
        }
    }

    private fun start() {
        val socket = if (viaHelper) openHelper() else null
        if (socket != null) {
            link = socket
            input = socket.outputStream.bufferedWriter()
            output = socket.inputStream.bufferedReader()
            return
        }
        val p = ProcessBuilder("su").redirectErrorStream(true).start()
        process = p
        link = Closeable { p.destroy() }
        input = p.outputStream.bufferedWriter()
        output = p.inputStream.bufferedReader()
    }

    private fun close() {
        runCatching { input?.close() }
        runCatching { link?.close() }
        process = null
        link = null
        input = null
        output = null
    }
}
