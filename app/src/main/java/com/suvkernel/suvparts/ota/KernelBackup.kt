package com.suvkernel.suvparts.ota

import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.root.RootShell

/**
 * One copy of the kernel the phone ran before the last flash: the boot and
 * dtbo partitions of the active slot, the two that the AnyKernel3 zip writes.
 * Kept under /data/adb (or the helper's /data/misc/suvparts), which only root can
 * read and a factory reset clears.
 */
object KernelBackup {
    private val DIR get() = "${Nodes.APP_ROOT_DIR}/backup"
    private val INFO get() = "$DIR/info"
    /** Partitions the Suvkernel zip changes, so the ones a rollback has to put back */
    private val PARTS = listOf("boot", "dtbo")
    private const val BY_NAME = "/dev/block/by-name"

    data class Info(val label: String, val savedAt: Long, val slot: String)

    suspend fun info(): Info? {
        val lines = RootShell.run("cat $INFO 2>/dev/null").out
        val map = lines.mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val at = map["time"]?.toLongOrNull() ?: return null
        return Info(map["label"].orEmpty(), at * 1000, map["slot"].orEmpty())
    }

    /**
     * Copies the active slot's partitions and records their SHA-256, so a
     * damaged copy is never written back. [label] names the kernel, like "#111".
     */
    suspend fun save(label: String): Boolean {
        val copy = PARTS.joinToString(" && ") { p ->
            "dd if=$BY_NAME/$p\$s of=$DIR/$p.img.tmp bs=4M 2>/dev/null"
        }
        val sums = PARTS.joinToString(" ") { "$it.img" }
        val script = "s=\$(getprop ro.boot.slot_suffix); mkdir -p $DIR && cd $DIR && $copy && " +
            PARTS.joinToString(" && ") { "mv $it.img.tmp $it.img" } +
            " && sha256sum $sums > sums && " +
            "printf 'label=%s\\ntime=%s\\nslot=%s\\n' ${SysFs.quote(label)} \$(date +%s) \"\$s\" > $INFO" +
            " || { rm -f $DIR/*.tmp; false; }"
        return RootShell.run(script).ok
    }

    /** Writes the copy back to the active slot after checking it; needs a reboot to take */
    suspend fun restore(): Boolean {
        val write = PARTS.joinToString(" && ") { p -> "dd if=$p.img of=$BY_NAME/$p\$s bs=4M 2>/dev/null" }
        val script = "s=\$(getprop ro.boot.slot_suffix); cd $DIR && sha256sum -c sums >/dev/null 2>&1 && $write && sync"
        return RootShell.run(script).ok
    }
}
