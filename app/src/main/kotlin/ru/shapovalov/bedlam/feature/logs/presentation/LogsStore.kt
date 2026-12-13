package ru.shapovalov.bedlam.feature.logs.presentation

import com.arkivanov.mvikotlin.core.store.Store
import ru.shapovalov.bedlam.feature.logs.data.DroppedLines
import ru.shapovalov.hysteria.api.HysteriaClient

interface LogsStore : Store<LogsStore.Intent, LogsStore.State, Nothing> {

    sealed interface Intent {
        data class SetForeground(val foreground: Boolean) : Intent
        data class ChangeMinLevel(val level: HysteriaClient.LogLevel) : Intent
        data class ChangeQuery(val query: String) : Intent
        data class SelectSource(val source: String?) : Intent
        data object ResetFilters : Intent
        data object TogglePaused : Intent
        data object Clear : Intent
    }

    data class State(
        val liveEntries: List<HysteriaClient.LogEntry> = emptyList(),
        val liveRemovedCount: Long = 0L,
        val pausedSnapshot: List<HysteriaClient.LogEntry>? = null,
        val pausedSnapshotLastSeq: Long = -1L,
        val minLevel: HysteriaClient.LogLevel = HysteriaClient.LogLevel.INFO,
        val query: String = "",
        val selectedSource: String? = null,
        val visibleEntries: List<HysteriaClient.LogEntry> = emptyList(),
        val dropped: DroppedLines = DroppedLines(),
    ) {
        val isPaused: Boolean get() = pausedSnapshot != null
        val droppedCount: Long get() = dropped.atLeast(minLevel)
        val hasActiveFilter: Boolean
            get() = minLevel != HysteriaClient.LogLevel.DEBUG ||
                query.isNotBlank() ||
                selectedSource != null
        val hasAnyEntries: Boolean
            get() = liveEntries.isNotEmpty() || !pausedSnapshot.isNullOrEmpty()
        val pausedNewCount: Int
            get() = if (!isPaused) {
                0
            } else {
                liveEntries.count { it.seq > pausedSnapshotLastSeq }
            }
    }
}
