package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Lists one folder of /sys or /proc/sys with a short preview of every file */
object SysBrowser {
    /** Folders that can be browsed; writes are limited to [Nodes.EDITABLE_ROOTS] as well */
    val ROOTS = listOf("/sys", "/proc/sys")
    /** Most of a file shown in a folder listing */
    private const val PREVIEW_BYTES = 160
    /** Some sysfs files block on read; they are given up after this */
    private const val READ_TIMEOUT_S = 1

    data class Entry(val name: String, val dir: Boolean, val writable: Boolean, val preview: String?)

    fun allowed(path: String) =
        !path.contains("..") && ROOTS.any { path == it || path.startsWith("$it/") }

    suspend fun list(dir: String): List<Entry>? {
        if (!allowed(dir)) return null
        // A subshell, so cd and exit do not touch the shared root shell
        val script = "(cd ${SysFs.quote(dir)} 2>/dev/null || exit 1; for f in *; do [ -e \"\$f\" ] || continue; " +
            "if [ -d \"\$f\" ]; then echo \"d|\$f\"; else " +
            "echo \"f|\$f|\$(stat -L -c %a \"\$f\" 2>/dev/null)|\$(timeout $READ_TIMEOUT_S head -c $PREVIEW_BYTES \"\$f\" 2>/dev/null " +
            "| tr '\\n\\t\\r' '   ')\"; fi; done)"
        val r = RootShell.run(script)
        if (!r.ok && r.out.isEmpty()) return null
        return r.out.mapNotNull { l ->
            val p = l.split('|', limit = 4)
            when (p[0]) {
                "d" -> Entry(p.getOrElse(1) { return@mapNotNull null }, dir = true, writable = false, preview = null)
                "f" -> if (p.size >= 3) Entry(
                    p[1], dir = false,
                    writable = p[2].firstOrNull()?.digitToIntOrNull()?.and(2) == 2,
                    preview = p.getOrNull(3)?.let(::printable)?.ifEmpty { null },
                ) else null
                else -> null
            }
        }.sortedWith(compareBy({ !it.dir }, { it.name }))
    }

    /** Binary files show as dots instead of control characters */
    fun printable(s: String) = s.map { if (it < ' ' || it == '\u007f') '·' else it }.joinToString("")
        .replace(Regex(" +"), " ").trim()
}
