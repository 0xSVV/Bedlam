package ru.shapovalov.bedlam.feature.logs.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.appfilter.domain.repository.AppFilterRepository
import ru.shapovalov.bedlam.core.profile.domain.repository.ProfileRepository
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.hysteria.api.HysteriaClient
import java.time.ZonedDateTime

enum class LogExportScope {
    Visible,
    Full,
}

data class FrozenLogExportSnapshot(
    val visibleEntries: List<HysteriaClient.LogEntry>,
    val fullEntries: List<HysteriaClient.LogEntry>,
    val dropped: DroppedLines,
    val minLevel: HysteriaClient.LogLevel,
    val isPaused: Boolean,
    val capturedAt: ZonedDateTime,
    val visibleRedactedText: String,
    val visibleRawText: String,
    val fullRedactedText: String,
    val fullRawText: String,
) {
    fun entriesFor(scope: LogExportScope): List<HysteriaClient.LogEntry> = when (scope) {
        LogExportScope.Visible -> visibleEntries
        LogExportScope.Full -> fullEntries
    }

    fun textFor(scope: LogExportScope, hideAddresses: Boolean): String = when (scope) {
        LogExportScope.Visible -> if (hideAddresses) visibleRedactedText else visibleRawText
        LogExportScope.Full -> if (hideAddresses) fullRedactedText else fullRawText
    }
}

class LogExporter internal constructor(
    private val buffer: LogBuffer,
    private val client: HysteriaClient,
    private val routing: RoutingRepository,
    private val appFilter: AppFilterRepository,
    private val profiles: ProfileRepository,
    private val workDispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(
        buffer: LogBuffer,
        client: HysteriaClient,
        routing: RoutingRepository,
        appFilter: AppFilterRepository,
        profiles: ProfileRepository,
    ) : this(buffer, client, routing, appFilter, profiles, Dispatchers.Default)

    suspend fun export(
        device: LogExportDevice,
        exportedAt: ZonedDateTime,
        hideAddresses: Boolean,
    ): String {
        val snapshot = buffer.current()
        val frozenEntries = snapshot.entries.toList()
        val connectionState = client.state.value
        return withContext(workDispatcher) {
            formatEntries(
                entries = frozenEntries,
                dropped = snapshot.dropped,
                connectionState = connectionState,
                device = device,
                exportedAt = exportedAt,
                hideAddresses = hideAddresses,
            )
        }
    }

    suspend fun captureSnapshot(
        visibleEntries: List<HysteriaClient.LogEntry>,
        minLevel: HysteriaClient.LogLevel,
        isPaused: Boolean,
        device: LogExportDevice,
        exportedAt: ZonedDateTime,
    ): FrozenLogExportSnapshot {
        // Freeze live mutable state immediately on entry before switching to the worker dispatcher.
        val frozenVisible = visibleEntries.toList()
        val bufferSnapshot = buffer.current()
        val frozenFull = bufferSnapshot.entries.toList()
        val connectionState = client.state.value

        return withContext(workDispatcher) {
            currentCoroutineContext().ensureActive()
            val routingConfig = routing.get()
            val appFilterConfig = appFilter.get()
            val profileSnapshot = profiles.observeAll().first()
            currentCoroutineContext().ensureActive()

            val connection = connectionSummary(connectionState, exportedAt.zone)
            val routingLine = routingSummary(routingConfig, appFilterConfig)
            val rules = redactionRules(
                profiles = profileSnapshot,
                customDns = routingConfig.customDns,
                directCustomDns = routingConfig.directCustomDns,
            )

            suspend fun buildText(entries: List<HysteriaClient.LogEntry>, hideAddresses: Boolean): String {
                currentCoroutineContext().ensureActive()
                val header = LogExportHeader(
                    exportedAt = exportedAt,
                    device = device,
                    connection = connection,
                    routing = routingLine,
                    dropped = bufferSnapshot.dropped,
                    addressesHidden = hideAddresses,
                )
                val raw = formatLogExport(entries, header)
                currentCoroutineContext().ensureActive()
                return if (hideAddresses) redactAddresses(raw, rules) else raw
            }

            FrozenLogExportSnapshot(
                visibleEntries = frozenVisible,
                fullEntries = frozenFull,
                dropped = bufferSnapshot.dropped,
                minLevel = minLevel,
                isPaused = isPaused,
                capturedAt = exportedAt,
                visibleRedactedText = buildText(frozenVisible, hideAddresses = true),
                visibleRawText = buildText(frozenVisible, hideAddresses = false),
                fullRedactedText = buildText(frozenFull, hideAddresses = true),
                fullRawText = buildText(frozenFull, hideAddresses = false),
            )
        }
    }

    private suspend fun formatEntries(
        entries: List<HysteriaClient.LogEntry>,
        dropped: DroppedLines,
        connectionState: ru.shapovalov.hysteria.ConnectionState,
        device: LogExportDevice,
        exportedAt: ZonedDateTime,
        hideAddresses: Boolean,
    ): String {
        val routingConfig = routing.get()
        val appFilterConfig = appFilter.get()
        val profileSnapshot = profiles.observeAll().first()
        val header = LogExportHeader(
            exportedAt = exportedAt,
            device = device,
            connection = connectionSummary(connectionState, exportedAt.zone),
            routing = routingSummary(routingConfig, appFilterConfig),
            dropped = dropped,
            addressesHidden = hideAddresses,
        )
        val text = formatLogExport(entries, header)
        if (!hideAddresses) return text
        return redactAddresses(
            text,
            redactionRules(
                profiles = profileSnapshot,
                customDns = routingConfig.customDns,
                directCustomDns = routingConfig.directCustomDns,
            ),
        )
    }
}
