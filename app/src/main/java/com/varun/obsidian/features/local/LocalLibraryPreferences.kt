package com.varun.obsidian.features.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared local library & filter preferences modeled after Lotus's `Settings.kt`.
 * Reactively observed by both [LocalMusicViewModel] and the `Library & Filters` settings page.
 */
@Singleton
class LocalLibraryPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("obsidian_lotus_local_prefs", Context.MODE_PRIVATE)

    private val _isScanModeInclusive = MutableStateFlow(prefs.getBoolean(KEY_SCAN_INCLUSIVE, false))
    val isScanModeInclusive: StateFlow<Boolean> = _isScanModeInclusive.asStateFlow()

    private val _scanMusicFolder = MutableStateFlow(prefs.getBoolean(KEY_SCAN_MUSIC_FOLDER, true))
    val scanMusicFolder: StateFlow<Boolean> = _scanMusicFolder.asStateFlow()

    private val _includedFolders = MutableStateFlow(
        prefs.getStringSet(KEY_INCLUDED_FOLDERS, emptySet())?.toSet().orEmpty()
    )
    val includedFolders: StateFlow<Set<String>> = _includedFolders.asStateFlow()

    private val _excludedFolders = MutableStateFlow(
        prefs.getStringSet(KEY_EXCLUDED_FOLDERS, emptySet())?.toSet().orEmpty()
    )
    val excludedFolders: StateFlow<Set<String>> = _excludedFolders.asStateFlow()

    private val _ignoreShortTracks = MutableStateFlow(prefs.getBoolean(KEY_IGNORE_SHORT, false))
    val ignoreShortTracks: StateFlow<Boolean> = _ignoreShortTracks.asStateFlow()

    private val _scanOnAppLaunch = MutableStateFlow(prefs.getBoolean(KEY_SCAN_ON_LAUNCH, true))
    val scanOnAppLaunch: StateFlow<Boolean> = _scanOnAppLaunch.asStateFlow()

    private val _loopFolderPlayback = MutableStateFlow(prefs.getBoolean(KEY_LOOP_FOLDER_PLAYBACK, true))
    val loopFolderPlayback: StateFlow<Boolean> = _loopFolderPlayback.asStateFlow()

    private val _gridMode = MutableStateFlow(prefs.getBoolean(KEY_GRID_MODE, true))
    val gridMode: StateFlow<Boolean> = _gridMode.asStateFlow()

    private val _defaultTab = MutableStateFlow(
        LocalTab.entries.find { it.name == prefs.getString(KEY_DEFAULT_TAB, null) } ?: LocalTab.TRACKS
    )
    val defaultTab: StateFlow<LocalTab> = _defaultTab.asStateFlow()

    private val _trackSort = MutableStateFlow(
        LocalTrackSort.entries.find { it.name == prefs.getString(KEY_TRACK_SORT, null) } ?: LocalTrackSort.TITLE
    )
    val trackSort: StateFlow<LocalTrackSort> = _trackSort.asStateFlow()

    private val _collectionSort = MutableStateFlow(
        LocalCollectionSort.entries.find { it.name == prefs.getString(KEY_COLLECTION_SORT, null) }
            ?: LocalCollectionSort.TITLE
    )
    val collectionSort: StateFlow<LocalCollectionSort> = _collectionSort.asStateFlow()

    private val _sortOrder = MutableStateFlow(
        LocalSortOrder.entries.find { it.name == prefs.getString(KEY_SORT_ORDER, null) } ?: LocalSortOrder.ASC
    )
    val sortOrder: StateFlow<LocalSortOrder> = _sortOrder.asStateFlow()

    private val _filterVersion = MutableStateFlow(0)
    val filterVersion: StateFlow<Int> = _filterVersion.asStateFlow()

    private val _customOrders = MutableStateFlow(loadAllCustomOrders())
    val customOrders: StateFlow<Map<String, List<Long>>> = _customOrders.asStateFlow()

    private val _customTitles = MutableStateFlow(loadAllCustomTitles())
    val customTitles: StateFlow<Map<Long, String>> = _customTitles.asStateFlow()

    private fun loadAllCustomTitles(): Map<Long, String> {
        val result = mutableMapOf<Long, String>()
        for ((key, value) in prefs.all) {
            if (key.startsWith(KEY_CUSTOM_TITLE_PREFIX) && value is String && value.isNotBlank()) {
                val trackId = key.removePrefix(KEY_CUSTOM_TITLE_PREFIX).toLongOrNull() ?: continue
                result[trackId] = value
            }
        }
        return result
    }

    fun saveCustomTitle(trackId: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val next = _customTitles.value.toMutableMap().apply { put(trackId, clean) }
        _customTitles.value = next
        prefs.edit().putString(KEY_CUSTOM_TITLE_PREFIX + trackId, clean).commit()
    }

    fun removeCustomTitle(trackId: Long) {
        if (trackId !in _customTitles.value) return
        val next = _customTitles.value.toMutableMap().apply { remove(trackId) }
        _customTitles.value = next
        prefs.edit().remove(KEY_CUSTOM_TITLE_PREFIX + trackId).commit()
    }

    private fun loadAllCustomOrders(): Map<String, List<Long>> {
        val result = mutableMapOf<String, List<Long>>()
        for ((key, value) in prefs.all) {
            if (key.startsWith(KEY_CUSTOM_ORDER_PREFIX) && value is String && value.isNotBlank()) {
                val collectionKey = key.removePrefix(KEY_CUSTOM_ORDER_PREFIX)
                val ids = value.split(',').mapNotNull { it.toLongOrNull() }
                if (ids.isNotEmpty()) result[collectionKey] = ids
            }
        }
        return result
    }

    fun saveCustomOrder(collectionKey: String, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        val next = _customOrders.value.toMutableMap().apply { put(collectionKey, trackIds) }
        _customOrders.value = next
        prefs.edit()
            .putString(KEY_CUSTOM_ORDER_PREFIX + collectionKey, trackIds.joinToString(","))
            .apply()
    }

    fun clearCustomOrder(collectionKey: String) {
        if (collectionKey !in _customOrders.value) return
        val next = _customOrders.value.toMutableMap().apply { remove(collectionKey) }
        _customOrders.value = next
        prefs.edit()
            .remove(KEY_CUSTOM_ORDER_PREFIX + collectionKey)
            .apply()
    }

    fun removeTrackIdFromAllCustomOrders(trackId: Long) {
        val current = _customOrders.value
        val editor = prefs.edit()
        var changed = false
        val next = current.toMutableMap()
        for ((key, ids) in current) {
            if (trackId in ids) {
                val filtered = ids.filterNot { it == trackId }
                if (filtered.isEmpty()) {
                    next.remove(key)
                    editor.remove(KEY_CUSTOM_ORDER_PREFIX + key)
                } else {
                    next[key] = filtered
                    editor.putString(KEY_CUSTOM_ORDER_PREFIX + key, filtered.joinToString(","))
                }
                changed = true
            }
        }
        if (changed) {
            _customOrders.value = next
            editor.apply()
        }
    }

    fun setScanModeInclusive(value: Boolean) {
        _isScanModeInclusive.value = value
        prefs.edit().putBoolean(KEY_SCAN_INCLUSIVE, value).apply()
        bumpFilterVersion()
    }

    fun setScanMusicFolder(value: Boolean) {
        _scanMusicFolder.value = value
        prefs.edit().putBoolean(KEY_SCAN_MUSIC_FOLDER, value).apply()
        bumpFilterVersion()
    }

    fun toggleIncludedFolder(path: String) {
        val current = _includedFolders.value
        val next = if (path in current) current - path else current + path
        _includedFolders.value = next
        prefs.edit().putStringSet(KEY_INCLUDED_FOLDERS, next).apply()
        bumpFilterVersion()
    }

    fun toggleExcludedFolder(path: String) {
        val current = _excludedFolders.value
        val next = if (path in current) current - path else current + path
        _excludedFolders.value = next
        prefs.edit().putStringSet(KEY_EXCLUDED_FOLDERS, next).apply()
        bumpFilterVersion()
    }

    fun setIgnoreShortTracks(value: Boolean) {
        _ignoreShortTracks.value = value
        prefs.edit().putBoolean(KEY_IGNORE_SHORT, value).apply()
        bumpFilterVersion()
    }

    fun setScanOnAppLaunch(value: Boolean) {
        _scanOnAppLaunch.value = value
        prefs.edit().putBoolean(KEY_SCAN_ON_LAUNCH, value).apply()
    }

    fun setLoopFolderPlayback(value: Boolean) {
        _loopFolderPlayback.value = value
        prefs.edit().putBoolean(KEY_LOOP_FOLDER_PLAYBACK, value).apply()
    }

    fun setGridMode(value: Boolean) {
        _gridMode.value = value
        prefs.edit().putBoolean(KEY_GRID_MODE, value).apply()
    }

    fun setDefaultTab(tab: LocalTab) {
        _defaultTab.value = tab
        prefs.edit().putString(KEY_DEFAULT_TAB, tab.name).apply()
    }

    fun setTrackSort(sort: LocalTrackSort) {
        _trackSort.value = sort
        prefs.edit().putString(KEY_TRACK_SORT, sort.name).apply()
    }

    fun setCollectionSort(sort: LocalCollectionSort) {
        _collectionSort.value = sort
        prefs.edit().putString(KEY_COLLECTION_SORT, sort.name).apply()
    }

    fun setSortOrder(order: LocalSortOrder) {
        _sortOrder.value = order
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    fun bumpFilterVersion() {
        _filterVersion.value += 1
    }

    companion object {
        private const val KEY_SCAN_INCLUSIVE = "is_scan_mode_inclusive"
        private const val KEY_SCAN_MUSIC_FOLDER = "scan_music_folder"
        private const val KEY_INCLUDED_FOLDERS = "included_scan_folders"
        private const val KEY_EXCLUDED_FOLDERS = "excluded_scan_folders"
        private const val KEY_IGNORE_SHORT = "ignore_short_tracks"
        private const val KEY_SCAN_ON_LAUNCH = "scan_on_app_launch"
        private const val KEY_LOOP_FOLDER_PLAYBACK = "loop_folder_playback"
        private const val KEY_GRID_MODE = "grid_mode"
        private const val KEY_DEFAULT_TAB = "default_tab"
        private const val KEY_TRACK_SORT = "track_sort"
        private const val KEY_COLLECTION_SORT = "collection_sort"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_CUSTOM_ORDER_PREFIX = "custom_order:"
        private const val KEY_CUSTOM_TITLE_PREFIX = "custom_title:"
    }
}
