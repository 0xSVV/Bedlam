package ru.shapovalov.bedlam.feature.logs.presentation

import com.arkivanov.mvikotlin.core.store.Reducer
import ru.shapovalov.bedlam.feature.logs.data.DroppedLines
import ru.shapovalov.hysteria.api.HysteriaClient

internal sealed interface Msg {
    data class LiveUpdated(
        val entries: List<HysteriaClient.LogEntry>,
        val dropped: DroppedLines,
        val removedCount: Long,
    ) : Msg
    data class MinLevelChanged(val level: HysteriaClient.LogLevel) : Msg
    data class QueryChanged(val query: String) : Msg
    data class SourceSelected(val source: String?) : Msg
    data object FiltersReset : Msg
    data class Paused(val snapshot: List<HysteriaClient.LogEntry>) : Msg
    data object Resumed : Msg
}

internal object LogsReducer : Reducer<LogsStore.State, Msg> {
    override fun LogsStore.State.reduce(msg: Msg): LogsStore.State = when (msg) {
        is Msg.LiveUpdated -> copy(
            liveEntries = msg.entries,
            liveRemovedCount = msg.removedCount,
            dropped = msg.dropped,
            visibleEntries = if (isPaused) visibleEntries else visibleAfter(msg),
        )
        is Msg.MinLevelChanged -> copy(minLevel = msg.level).withVisibleEntries()
        is Msg.QueryChanged -> copy(query = msg.query).withVisibleEntries()
        is Msg.SourceSelected -> copy(selectedSource = msg.source).withVisibleEntries()
        Msg.FiltersReset -> copy(
            minLevel = HysteriaClient.LogLevel.DEBUG,
            query = "",
            selectedSource = null,
        ).withVisibleEntries()
        is Msg.Paused -> copy(
            pausedSnapshot = msg.snapshot,
            pausedSnapshotLastSeq = msg.snapshot.lastOrNull()?.seq ?: -1L,
        ).withVisibleEntries()
        Msg.Resumed -> copy(
            pausedSnapshot = null,
            pausedSnapshotLastSeq = -1L,
        ).withVisibleEntries()
    }
}

private fun LogsStore.State.withVisibleEntries(): LogsStore.State =
    copy(visibleEntries = (pausedSnapshot ?: liveEntries).filterBy(minLevel, query, selectedSource))

private fun LogsStore.State.visibleAfter(
    update: Msg.LiveUpdated,
): List<HysteriaClient.LogEntry> {
    val entries = update.entries
    val onlyAppended = update.removedCount == liveRemovedCount && entries.size >= liveEntries.size
    val unfiltered = minLevel == HysteriaClient.LogLevel.DEBUG &&
        query.isBlank() &&
        selectedSource == null
    return when {
        unfiltered -> entries
        !onlyAppended -> entries.filterBy(minLevel, query, selectedSource)
        entries.size == liveEntries.size -> visibleEntries
        else -> {
            val added = entries.subList(liveEntries.size, entries.size)
                .filterBy(minLevel, query, selectedSource)
            if (added.isEmpty()) visibleEntries else visibleEntries + added
        }
    }
}

internal fun List<HysteriaClient.LogEntry>.filterBy(
    level: HysteriaClient.LogLevel,
    query: String,
    source: String?,
): List<HysteriaClient.LogEntry> {
    val needle = query.trim()
    val hasLevel = level != HysteriaClient.LogLevel.DEBUG
    val hasQuery = needle.isNotEmpty()
    val hasSource = !source.isNullOrBlank()
    if (!hasLevel && !hasQuery && !hasSource) return this
    return filter { entry ->
        (!hasLevel || entry.level >= level) &&
            (!hasSource || entry.source.equals(source, ignoreCase = true)) &&
            (!hasQuery ||
                entry.message.contains(needle, ignoreCase = true) ||
                entry.source.contains(needle, ignoreCase = true))
    }
}
