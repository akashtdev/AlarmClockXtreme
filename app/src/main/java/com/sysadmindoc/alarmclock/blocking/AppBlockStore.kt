package com.sysadmindoc.alarmclock.blocking

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/** What one alarm blocks after it is dismissed. */
data class AppBlockConfig(
    val enabled: Boolean = false,
    val minutes: Int = AppBlockStore.DEFAULT_MINUTES,
    val packages: Set<String> = emptySet()
) {
    val isUsable: Boolean get() = enabled && packages.isNotEmpty()
}

/** A block that is running now. */
data class ActiveAppBlock(
    val packages: Set<String>,
    val remainingMillis: Long
)

/**
 * Per-alarm block settings and the one running block.
 *
 * Kept out of the Room alarm table on purpose: the block outlives any single
 * alarm row, and this needs no schema migration.
 *
 * The running block is a countdown, not an end time. Each checkpoint stores
 * the time left and the elapsed-since-boot clock it was measured against, so
 * changing the wall clock or the time zone moves nothing. After a reboot the
 * elapsed clock starts again from zero; the boot count tells the two apart and
 * the block resumes with the time it had left when the phone went off.
 */
object AppBlockStore {
    const val DEFAULT_MINUTES = 30

    /** No early way out, so a single block is capped instead. */
    const val MAX_MINUTES = 240

    val DURATION_OPTIONS = listOf(15, 30, 45, 60, 90, 120, 180, 240)

    private const val PREFS = "app_block"
    private const val KEY_CONFIGS = "alarm_configs"
    private const val KEY_PACKAGES = "active_packages"
    private const val KEY_REMAINING = "active_remaining_ms"
    private const val KEY_CHECKPOINT_ELAPSED = "active_checkpoint_elapsed"
    private const val KEY_BOOT_COUNT = "active_boot_count"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    // ── Per-alarm settings ──────────────────────────────────────────────────

    fun config(context: Context, alarmId: Long): AppBlockConfig {
        val all = readConfigs(prefs(context))
        val json = all.optJSONObject(alarmId.toString()) ?: return AppBlockConfig()
        val packages = json.optJSONArray("packages")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()
        } ?: emptySet()
        return AppBlockConfig(
            enabled = json.optBoolean("enabled", false),
            minutes = clampMinutes(json.optInt("minutes", DEFAULT_MINUTES)),
            packages = packages
        )
    }

    fun saveConfig(context: Context, alarmId: Long, config: AppBlockConfig) {
        if (alarmId <= 0L) return
        val prefs = prefs(context)
        val all = readConfigs(prefs)
        if (!config.enabled && config.packages.isEmpty()) {
            all.remove(alarmId.toString())
        } else {
            all.put(
                alarmId.toString(),
                JSONObject()
                    .put("enabled", config.enabled)
                    .put("minutes", clampMinutes(config.minutes))
                    .put("packages", JSONArray(config.packages.sorted()))
            )
        }
        prefs.edit().putString(KEY_CONFIGS, all.toString()).apply()
    }

    private fun readConfigs(prefs: SharedPreferences): JSONObject =
        runCatching { JSONObject(prefs.getString(KEY_CONFIGS, null) ?: "{}") }.getOrElse { JSONObject() }

    fun clampMinutes(minutes: Int): Int = minutes.coerceIn(1, MAX_MINUTES)

    // ── The running block ───────────────────────────────────────────────────

    /**
     * Starts a block, or extends the one running: the package lists merge and
     * the longer of the two times wins, never their sum, so back-to-back
     * alarms can't stack past the cap.
     */
    fun start(context: Context, packages: Set<String>, minutes: Int) {
        if (packages.isEmpty()) return
        val current = active(context)
        val requested = clampMinutes(minutes) * 60_000L
        val merged = (current?.packages.orEmpty()) + packages
        val remaining = maxOf(current?.remainingMillis ?: 0L, requested)
        write(context, merged, remaining)
    }

    /** The running block, or null when there is none. Clears a finished one. */
    fun active(context: Context, bootCount: Int = bootCount(context)): ActiveAppBlock? {
        val prefs = prefs(context)
        val packages = prefs.getStringSet(KEY_PACKAGES, null)?.toSet().orEmpty()
        if (packages.isEmpty()) return null
        val remaining = remainingNow(
            storedRemaining = prefs.getLong(KEY_REMAINING, 0L),
            storedElapsed = prefs.getLong(KEY_CHECKPOINT_ELAPSED, 0L),
            storedBootCount = prefs.getInt(KEY_BOOT_COUNT, -1),
            nowElapsed = SystemClock.elapsedRealtime(),
            nowBootCount = bootCount
        )
        if (remaining <= 0L) {
            clear(context)
            return null
        }
        return ActiveAppBlock(packages, remaining)
    }

    /** Re-anchors the countdown to this boot's clock. Call it now and then. */
    fun checkpoint(context: Context, bootCount: Int = bootCount(context)): ActiveAppBlock? {
        val block = active(context, bootCount) ?: return null
        write(context, block.packages, block.remainingMillis, bootCount)
        return block
    }

    private fun write(
        context: Context,
        packages: Set<String>,
        remainingMillis: Long,
        bootCount: Int = bootCount(context)
    ) {
        prefs(context).edit()
            .putStringSet(KEY_PACKAGES, packages.toSet())
            .putLong(KEY_REMAINING, remainingMillis.coerceAtMost(MAX_MINUTES * 60_000L))
            .putLong(KEY_CHECKPOINT_ELAPSED, SystemClock.elapsedRealtime())
            .putInt(KEY_BOOT_COUNT, bootCount)
            .commit()
    }

    private fun clear(context: Context) {
        prefs(context).edit()
            .remove(KEY_PACKAGES)
            .remove(KEY_REMAINING)
            .remove(KEY_CHECKPOINT_ELAPSED)
            .remove(KEY_BOOT_COUNT)
            .commit()
    }

    /**
     * Time left now. Same boot: the stored time less what the elapsed clock
     * has run since. Different boot (or a clock that went backwards, which
     * only a reboot does): the stored time, untouched.
     */
    internal fun remainingNow(
        storedRemaining: Long,
        storedElapsed: Long,
        storedBootCount: Int,
        nowElapsed: Long,
        nowBootCount: Int
    ): Long {
        val sameBoot = storedBootCount == nowBootCount && nowElapsed >= storedElapsed
        val remaining = if (sameBoot) storedRemaining - (nowElapsed - storedElapsed) else storedRemaining
        return remaining.coerceIn(0L, MAX_MINUTES * 60_000L)
    }
}
