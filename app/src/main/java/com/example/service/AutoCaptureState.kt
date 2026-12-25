package com.example.service

import android.content.Context
import com.example.data.CaptureQualityFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AutoCaptureState(
    val isRunning: Boolean = false,
    val targetSourceId: String = "",
    val targetSourceName: String = "",
    val targetSourceCode: String = "",
    val country: String = "BR",
    val category: String = "all",
    val qualityFilter: CaptureQualityFilter = CaptureQualityFilter.HD_720,
    val intervalMinutes: Int = 15,
    val syncPlusLists: Boolean = true,
    val includePublicCatalog: Boolean = true,
    val autoPruneOffline: Boolean = true,
    val cyclesCompleted: Int = 0,
    val lastCheckedCount: Int = 0,
    val totalAdded: Int = 0,
    val totalPlusAdded: Int = 0,
    val totalPrunedOffline: Int = 0,
    val plusListCount: Int = 0,
    val lastCycleAt: Long = 0L,
    val statusText: String = "Parado",
    val lastError: String? = null,
    val lastM3u8Uri: String = "",
)

object AutoCaptureController {
    private const val PREFS_NAME = "streampulse_auto_capture"
    private const val KEY_SOURCE_ID = "source_id"
    private const val KEY_SOURCE_NAME = "source_name"
    private const val KEY_SOURCE_CODE = "source_code"
    private const val KEY_COUNTRY = "country"
    private const val KEY_CATEGORY = "category"
    private const val KEY_QUALITY = "quality"
    private const val KEY_INTERVAL = "interval_min"
    private const val KEY_SYNC_PLUS = "sync_plus_lists"
    private const val KEY_INCLUDE_PUBLIC = "include_public_catalog"
    private const val KEY_PRUNE_OFFLINE = "auto_prune_offline"
    private const val KEY_OFFSET = "scan_offset"
    private const val KEY_PLUS_OFFSET = "plus_scan_offset"
    private const val KEY_AUDIT_OFFSET = "audit_scan_offset"

    private val _state = MutableStateFlow(AutoCaptureState())
    val state: StateFlow<AutoCaptureState> = _state.asStateFlow()

    fun loadSavedConfig(context: Context): AutoCaptureState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val quality = runCatching {
            CaptureQualityFilter.valueOf(prefs.getString(KEY_QUALITY, CaptureQualityFilter.HD_720.name).orEmpty())
        }.getOrDefault(CaptureQualityFilter.HD_720)
        val restored = _state.value.copy(
            targetSourceId = prefs.getString(KEY_SOURCE_ID, "").orEmpty(),
            targetSourceName = prefs.getString(KEY_SOURCE_NAME, "").orEmpty(),
            targetSourceCode = prefs.getString(KEY_SOURCE_CODE, "").orEmpty(),
            country = prefs.getString(KEY_COUNTRY, "BR").orEmpty(),
            category = prefs.getString(KEY_CATEGORY, "all").orEmpty(),
            qualityFilter = quality,
            intervalMinutes = prefs.getInt(KEY_INTERVAL, 15).coerceIn(5, 120),
            syncPlusLists = prefs.getBoolean(KEY_SYNC_PLUS, true),
            includePublicCatalog = prefs.getBoolean(KEY_INCLUDE_PUBLIC, true),
            autoPruneOffline = prefs.getBoolean(KEY_PRUNE_OFFLINE, true),
        )
        _state.value = restored
        return restored
    }

    fun saveConfig(
        context: Context,
        sourceId: String,
        sourceName: String,
        sourceCode: String,
        country: String,
        category: String,
        qualityFilter: CaptureQualityFilter,
        intervalMinutes: Int,
        syncPlusLists: Boolean = _state.value.syncPlusLists,
        includePublicCatalog: Boolean = _state.value.includePublicCatalog,
        autoPruneOffline: Boolean = _state.value.autoPruneOffline,
    ) {
        val cleanInterval = intervalMinutes.coerceIn(5, 120)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCE_ID, sourceId)
            .putString(KEY_SOURCE_NAME, sourceName)
            .putString(KEY_SOURCE_CODE, sourceCode)
            .putString(KEY_COUNTRY, country)
            .putString(KEY_CATEGORY, category)
            .putString(KEY_QUALITY, qualityFilter.name)
            .putInt(KEY_INTERVAL, cleanInterval)
            .putBoolean(KEY_SYNC_PLUS, syncPlusLists)
            .putBoolean(KEY_INCLUDE_PUBLIC, includePublicCatalog)
            .putBoolean(KEY_PRUNE_OFFLINE, autoPruneOffline)
            .apply()

        _state.update {
            it.copy(
                targetSourceId = sourceId,
                targetSourceName = sourceName,
                targetSourceCode = sourceCode,
                country = country,
                category = category,
                qualityFilter = qualityFilter,
                intervalMinutes = cleanInterval,
                syncPlusLists = syncPlusLists,
                includePublicCatalog = includePublicCatalog,
                autoPruneOffline = autoPruneOffline,
            )
        }
    }

    fun getAndAdvanceOffset(context: Context, step: Int, totalSize: Int): Int =
        advancePrefOffset(context, KEY_OFFSET, step, totalSize)

    fun getAndAdvancePlusOffset(context: Context, step: Int, totalSize: Int): Int =
        advancePrefOffset(context, KEY_PLUS_OFFSET, step, totalSize)

    fun getAndAdvanceAuditOffset(context: Context, step: Int, totalSize: Int): Int =
        advancePrefOffset(context, KEY_AUDIT_OFFSET, step, totalSize)

    private fun advancePrefOffset(context: Context, key: String, step: Int, totalSize: Int): Int {
        if (totalSize <= 0) return 0
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getInt(key, 0).coerceIn(0, (totalSize - 1).coerceAtLeast(0))
        val next = (current + step) % totalSize
        prefs.edit().putInt(key, next).apply()
        return current
    }

    fun update(transform: (AutoCaptureState) -> AutoCaptureState) {
        _state.update(transform)
    }
}
