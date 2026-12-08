package com.example.data.health

import android.content.Context

/**
 * SharedPreferences-backed deduplication ledger storing content fingerprints for meals,
 * body weights, and hydration records pushed to Health Connect.
 */
object HealthConnectLedgerStore {
    const val LEDGER_PREFS = "health_connect_sync_ledger"
    const val FULL_BACKFILL_FLAG_V3 = "health_connect_full_backfill_done_v3"
    const val KEY_MEAL_PREFIX = "meal|"
    const val KEY_WEIGHT_PREFIX = "weight|"
    const val KEY_HYDRATION_PREFIX = "hydration|"

    fun loadLedger(context: Context, prefix: String): MutableMap<String, String> {
        val prefs = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        val result = linkedMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(prefix) && value is String) {
                result[key.removePrefix(prefix)] = value
            }
        }
        return result
    }

    fun saveLedger(
        context: Context,
        prefix: String,
        ledger: Map<String, String>,
        replacePrefix: Boolean = false
    ) {
        val prefs = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (replacePrefix) {
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        }
        ledger.forEach { (k, v) -> editor.putString("$prefix$k", v) }
        editor.apply()
    }

    fun removeFromLedger(context: Context, prefix: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val editor = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE).edit()
        keys.forEach { editor.remove("$prefix$it") }
        editor.apply()
    }

    fun needsOneTimeBackfill(context: Context, flagKey: String?): Boolean {
        if (flagKey == null) return false
        val prefs = context.applicationContext.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        return !prefs.getBoolean(flagKey, false)
    }

    fun markOneTimeBackfillDone(context: Context, flagKey: String?) {
        if (flagKey == null) return
        val prefs = context.applicationContext.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(flagKey, true).commit()
    }
}
