package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * Kernel modules: the ones loaded now (from /proc/modules and /sys/module),
 * and a library of .ko files the user added, kept in [LIB_DIR] so they can
 * be loaded again later or at every boot.
 *
 * Suvkernel's own modules are loaded from the boot ramdisk, which is gone
 * once Android runs, so for those only what /sys/module shows is known.
 */
object Modules {
    val LIB_DIR get() = "${Nodes.APP_ROOT_DIR}/modules"

    /** A module name as the kernel writes it; anything else is never put in a command */
    private val NAME = Regex("^[A-Za-z0-9_-]+$")
    /** A module parameter as `name=value`, with no shell characters in it */
    private val PARAM = Regex("^[A-Za-z0-9_.-]+=[A-Za-z0-9_.,:/+-]*$")
    /** Longest value shown for a parameter */
    private const val PARAM_PREVIEW_BYTES = 120
    /** A sysfs read that takes longer than this is given up */
    private const val READ_TIMEOUT_S = 1

    data class Loaded(
        val name: String,
        val bytes: Long,
        val users: Int,
        val usedBy: List<String>,
        val permanent: Boolean,
        val state: String,
        /** Taint letters, e.g. O for out-of-tree, E for unsigned */
        val taint: String,
    )

    data class Param(val name: String, val value: String, val writable: Boolean)

    data class Details(
        val name: String,
        val info: Map<String, String>,
        val holders: List<String>,
        val params: List<Param>,
    )

    data class LibraryEntry(
        val path: String,
        val name: String,
        val info: Map<String, String>,
        val params: List<String>,
    ) {
        val file get() = path.substringAfterLast('/')
        val description get() = info["description"].orEmpty()
    }

    fun isName(s: String) = NAME.matches(s)
    fun badParams(params: String) = params.split(' ').filter { it.isNotBlank() && !PARAM.matches(it) }

    suspend fun loaded(): List<Loaded> = RootShell.run("cat /proc/modules").out.mapNotNull { line ->
        // name size refcount used_by state address [taint]
        val p = line.trim().split(Regex("\\s+"), limit = 7)
        if (p.size < 5) return@mapNotNull null
        val usedField = p[3]
        Loaded(
            name = p[0],
            bytes = p[1].toLongOrNull() ?: 0,
            users = p[2].toIntOrNull() ?: 0,
            usedBy = usedField.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "-" && it != "[permanent]" },
            permanent = "[permanent]" in usedField,
            state = p[4].trimEnd(','),
            taint = p.getOrNull(6)?.trim('(', ')').orEmpty(),
        )
    }.sortedBy { it.name }

    suspend fun details(name: String): Details? {
        if (!isName(name)) return null
        val d = "/sys/module/$name"
        val script = "for f in version srcversion initstate refcnt coresize initsize taint; do " +
            "[ -e $d/\$f ] && echo \"i|\$f|\$(timeout $READ_TIMEOUT_S cat $d/\$f 2>/dev/null)\"; done; " +
            "for h in $d/holders/*; do [ -e \"\$h\" ] && echo \"h|\${h##*/}\"; done; " +
            "for p in $d/parameters/*; do [ -e \"\$p\" ] || continue; " +
            "echo \"p|\${p##*/}|\$(stat -c %a \"\$p\")|\$(timeout $READ_TIMEOUT_S head -c $PARAM_PREVIEW_BYTES \"\$p\" 2>/dev/null | tr '\\n' ' ')\"; done"
        val out = RootShell.run(script).out
        val info = mutableMapOf<String, String>()
        val holders = mutableListOf<String>()
        val params = mutableListOf<Param>()
        out.forEach { l ->
            val p = l.split('|', limit = 4)
            when (p[0]) {
                "i" -> if (p.size >= 3 && p[2].isNotBlank()) info[p[1]] = p[2].trim()
                "h" -> if (p.size >= 2) holders += p[1]
                // A write bit for the owner (root) in the mode means it can be changed
                "p" -> if (p.size >= 4) params += Param(p[1], SysBrowser.printable(p[3]), p[2].firstOrNull()?.digitToIntOrNull()?.and(2) == 2)
            }
        }
        return Details(name, info, holders, params.sortedBy { it.name })
    }

    suspend fun setParam(module: String, param: String, value: String): Boolean {
        if (!isName(module) || !isName(param)) return false
        return SysFs.write("/sys/module/$module/parameters/$param", value)
    }

    /** rmmod; the error text when the kernel says no (in use, permanent) */
    suspend fun unload(name: String): String? {
        if (!isName(name)) return "Bad module name"
        val r = RootShell.run("rmmod $name 2>&1")
        return if (r.ok) null else r.text.ifBlank { "rmmod failed" }
    }

    /** insmod; the error text when the kernel refuses the module */
    suspend fun load(path: String, params: String = ""): String? {
        if (!path.startsWith("$LIB_DIR/") || path.contains("..")) return "Only modules in the library can be loaded"
        if (badParams(params).isNotEmpty()) return "Parameters must look like name=value"
        // Android lets only root load a module from /data; the ROM's helper can load the ones it ships
        if (RootShell.viaHelper) return "Loading your own modules needs root"
        val r = RootShell.run("insmod ${SysFs.quote(path)} ${params.trim()} 2>&1")
        return if (r.ok) null else r.text.ifBlank { "insmod failed" }
    }

    suspend fun library(): List<LibraryEntry> {
        val out = RootShell.run(
            "for f in $LIB_DIR/*.ko; do [ -f \"\$f\" ] || continue; echo \"@@ \$f\"; modinfo \"\$f\" 2>/dev/null; done"
        ).out
        val entries = mutableListOf<LibraryEntry>()
        var path: String? = null
        var info = mutableMapOf<String, String>()
        var params = mutableListOf<String>()
        fun flush() {
            val p = path ?: return
            val name = info["name"] ?: p.substringAfterLast('/').removeSuffix(".ko").replace('-', '_')
            entries += LibraryEntry(p, name, info, params)
        }
        out.forEach { l ->
            if (l.startsWith("@@ ")) {
                flush()
                path = l.removePrefix("@@ ").trim(); info = mutableMapOf(); params = mutableListOf()
            } else {
                val key = l.substringBefore(':').trim()
                val value = l.substringAfter(':', "").trim()
                if (key.isEmpty() || value.isEmpty()) return@forEach
                if (key == "parm") params += value else info.putIfAbsent(key, value)
            }
        }
        flush()
        return entries.sortedBy { it.name }
    }

    /** Copies a .ko the app already wrote to its own storage into the library */
    suspend fun addToLibrary(source: String, fileName: String): String? {
        val safe = fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .let { if (it.endsWith(".ko")) it else "$it.ko" }
        val dest = "$LIB_DIR/$safe"
        val r = RootShell.run("mkdir -p $LIB_DIR && cp ${SysFs.quote(source)} ${SysFs.quote(dest)} && chmod 644 ${SysFs.quote(dest)} 2>&1")
        return if (r.ok) null else r.text.ifBlank { "Could not copy the module" }
    }

    suspend fun removeFromLibrary(path: String): Boolean {
        if (!path.startsWith("$LIB_DIR/") || path.contains("..")) return false
        return RootShell.run("rm -f ${SysFs.quote(path)}").ok
    }

    /** Loads the modules chosen for boot that are not loaded yet; returns how many loaded */
    suspend fun loadAtBoot(chosen: Map<String, String>): Int {
        val now = loaded().map { it.name }.toSet()
        val lib = library().associateBy { it.path }
        return chosen.count { (path, params) ->
            val entry = lib[path] ?: return@count false
            entry.name !in now && load(path, params) == null
        }
    }
}
