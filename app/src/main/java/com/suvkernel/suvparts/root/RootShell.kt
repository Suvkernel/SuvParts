package com.suvkernel.suvparts.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter

/**
 * One long-lived `su` shell, so a once-a-second refresh does not start a new
 * root process (and a KernelSU/Magisk log entry) every time.
 */
object RootShell {
    /** Printed after each command with its exit status, to find where its output ends */
    private const val END_MARKER = "__SUVPARTS_END__"

    data class Result(val code: Int, val out: List<String>) {
        val ok get() = code == 0
        val text get() = out.joinToString("\n")
    }

    private val lock = Mutex()
    private var process: Process? = null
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

    /** True when `su` is granted to this app */
    suspend fun isGranted(): Boolean = run("id -u").let { it.ok && it.text.trim() == "0" }

    private fun exec(command: String): Result {
        val shell = process?.takeIf { it.isAlive } ?: start()
        val writer = input ?: error("no shell")
        val reader = output ?: error("no shell")
        writer.write("$command\n")
        writer.write("echo \"$END_MARKER \$?\"\n")
        writer.flush()

        val lines = mutableListOf<String>()
        while (true) {
            val line = reader.readLine() ?: run {
                // The shell died: su was denied or killed
                close()
                return Result(if (shell.isAlive) -1 else shell.exitValue(), lines)
            }
            if (line.startsWith(END_MARKER)) {
                val code = line.removePrefix(END_MARKER).trim().toIntOrNull() ?: -1
                return Result(code, lines)
            }
            lines += line
        }
    }

    private fun start(): Process {
        val p = ProcessBuilder("su").redirectErrorStream(true).start()
        process = p
        input = p.outputStream.bufferedWriter()
        output = p.inputStream.bufferedReader()
        return p
    }

    private fun close() {
        runCatching { input?.close() }
        process?.destroy()
        process = null
        input = null
        output = null
    }
}
