package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Reads and writes kernel files through the root shell */
object SysFs {
    private const val MARK = "@@SUVPARTS@@"

    /** Reads many files in one root call; a missing or unreadable file maps to null */
    suspend fun readMany(paths: Collection<String>): Map<String, String?> {
        if (paths.isEmpty()) return emptyMap()
        // $(<file) is read by the shell itself; cat forks a process per file, which at a
        // half-second refresh cost close to a whole core
        val script = paths.joinToString(";") { p ->
            "echo '$MARK ${p.q()}'; v=\$(<${quote(p)}) 2>/dev/null && { print -r -- \"\$v\"; echo '$MARK.ok'; }"
        }
        val result = RootShell.run(script)
        if (result.code == -1) return emptyMap()
        val out = HashMap<String, String?>()
        var current: String? = null
        val buf = StringBuilder()
        for (line in result.out) {
            when {
                line == "$MARK.ok" -> {
                    current?.let { out[it] = buf.toString().trimEnd() }
                }
                line.startsWith("$MARK ") -> {
                    current = line.removePrefix("$MARK ")
                    out.putIfAbsent(current, null)
                    buf.clear()
                }
                else -> {
                    if (buf.isNotEmpty()) buf.append('\n')
                    buf.append(line)
                }
            }
        }
        return out
    }

    suspend fun read(path: String): String? = readMany(listOf(path))[path]

    suspend fun write(path: String, value: String): Boolean =
        RootShell.run("echo ${quote(value)} > ${quote(path)}").ok

    /** Single-quotes a value for the shell */
    fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
    private fun String.q() = replace("'", "")

    /** The `[selected]` entry of files like scheduler and comp_algorithm */
    fun selected(raw: String?): String =
        raw?.let { Regex("\\[([^\\]]+)]").find(it)?.groupValues?.get(1) }.orEmpty()

    /** All entries of such a file, brackets removed */
    fun choices(raw: String?): List<String> =
        raw.orEmpty().replace("[", "").replace("]", "").split(Regex("\\s+")).filter { it.isNotBlank() }
}
