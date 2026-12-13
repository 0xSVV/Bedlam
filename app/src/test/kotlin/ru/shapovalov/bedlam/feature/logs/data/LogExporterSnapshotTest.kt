package ru.shapovalov.bedlam.feature.logs.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.bedlam.core.routing.domain.model.RoutingConfig
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.bedlam.testing.FakeAppFilterRepository
import ru.shapovalov.bedlam.testing.FakeHysteriaClient
import ru.shapovalov.bedlam.testing.FakeProfileRepository
import ru.shapovalov.bedlam.testing.FakeRoutingRepository
import ru.shapovalov.hysteria.api.HysteriaClient.LogEntry
import ru.shapovalov.hysteria.api.HysteriaClient.LogLevel
import java.io.IOException
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class LogExporterSnapshotTest {

    private val device = LogExportDevice(
        appVersionName = "2.0.0",
        appVersionCode = 200,
        coreVersion = "2.6.0",
        manufacturer = "Test",
        model = "Phone",
        androidRelease = "15",
        sdkInt = 35,
        abis = listOf("arm64-v8a"),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `frozen snapshot preserves visible and full sets even after new entries arrive`() = runTest {
        val client = FakeHysteriaClient()
        val buffer = LogBuffer(client, backgroundScope)
        runCurrent()
        val exporter = LogExporter(
            buffer = buffer,
            client = client,
            routing = FakeRoutingRepository(),
            appFilter = FakeAppFilterRepository(),
            profiles = FakeProfileRepository(),
        )
        val infoEntry = LogEntry(seq = 1, timestampMillis = 1000L, level = LogLevel.INFO, source = "vpn", message = "started")
        val warnEntry = LogEntry(seq = 2, timestampMillis = 2000L, level = LogLevel.WARN, source = "vpn", message = "warn-before-share 198.51.100.7")
        client.logEntries.emit(infoEntry)
        client.logEntries.emit(warnEntry)
        runCurrent()

        val snapshot = exporter.captureSnapshot(
            visibleEntries = listOf(warnEntry),
            minLevel = LogLevel.WARN,
            isPaused = true,
            device = device,
            exportedAt = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
        )

        // Inject new DEBUG and ERROR entries AFTER Share dialog opened.
        client.logEntries.emit(LogEntry(seq = 3, timestampMillis = 3000L, level = LogLevel.DEBUG, source = "vpn", message = "debug-after-share"))
        client.logEntries.emit(LogEntry(seq = 4, timestampMillis = 4000L, level = LogLevel.ERROR, source = "vpn", message = "error-after-share"))
        runCurrent()

        assertEquals(1, snapshot.entriesFor(LogExportScope.Visible).size)
        assertEquals(2, snapshot.entriesFor(LogExportScope.Full).size)

        val visibleRedacted = snapshot.textFor(LogExportScope.Visible, hideAddresses = true)
        assertTrue(visibleRedacted.contains("warn-before-share"))
        assertFalse(visibleRedacted.contains("198.51.100.7"))
        assertFalse(visibleRedacted.contains("error-after-share"))
        assertFalse(visibleRedacted.contains("debug-after-share"))
        assertFalse(visibleRedacted.contains("started"))

        val fullRaw = snapshot.textFor(LogExportScope.Full, hideAddresses = false)
        assertTrue(fullRaw.contains("started"))
        assertTrue(fullRaw.contains("198.51.100.7"))
        assertFalse(fullRaw.contains("error-after-share"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `snapshot preparation runs on worker dispatcher, handles large payloads past 4000 chars, and surfaces repo failures`() = runTest {
        val client = FakeHysteriaClient()
        val buffer = LogBuffer(client, backgroundScope)
        runCurrent()

        val workerExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "log-export-worker")
        }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            val observedThread = AtomicReference<String>()
            val delegateRouting = FakeRoutingRepository()
            val trackingRouting = object : RoutingRepository by delegateRouting {
                override suspend fun get(): RoutingConfig {
                    observedThread.set(Thread.currentThread().name)
                    return delegateRouting.get()
                }
            }

            val entries = (1..120).map { i ->
                LogEntry(
                    seq = i.toLong(),
                    timestampMillis = 1000L * i,
                    level = LogLevel.WARN,
                    source = "vpn",
                    message = "payload-line-$i " + "x".repeat(48) + " 198.51.100.${i % 250}",
                )
            } + LogEntry(
                seq = 121L,
                timestampMillis = 121_000L,
                level = LogLevel.ERROR,
                source = "vpn",
                message = "FINAL-MARKER-BEYOND-4000 203.0.113.42",
            )
            entries.forEach { client.logEntries.emit(it) }
            runCurrent()

            val exporter = LogExporter(
                buffer = buffer,
                client = client,
                routing = trackingRouting,
                appFilter = FakeAppFilterRepository(),
                profiles = FakeProfileRepository(),
                workDispatcher = workerDispatcher,
            )

            val snapshot = exporter.captureSnapshot(
                visibleEntries = entries,
                minLevel = LogLevel.WARN,
                isPaused = false,
                device = device,
                exportedAt = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
            )

            assertEquals("log-export-worker", observedThread.get())
            for (scope in LogExportScope.entries) {
                for (hide in listOf(true, false)) {
                    val payload = snapshot.textFor(scope, hide)
                    assertTrue(payload.length > 4_000, "Expected payload > 4000 chars for $scope/$hide")
                    assertTrue(
                        payload.trimEnd().lines().last().contains("FINAL-MARKER-BEYOND-4000"),
                        "Expected final line marker intact for $scope/$hide",
                    )
                    if (hide) {
                        assertFalse(payload.contains("203.0.113.42"))
                    } else {
                        assertTrue(payload.contains("203.0.113.42"))
                    }
                }
            }

            // Failing repository surfaces exception cleanly for caller Retry handling.
            val failingRouting = object : RoutingRepository by delegateRouting {
                override suspend fun get(): RoutingConfig = throw IOException("storage unavailable")
            }
            val failingExporter = LogExporter(
                buffer = buffer,
                client = client,
                routing = failingRouting,
                appFilter = FakeAppFilterRepository(),
                profiles = FakeProfileRepository(),
                workDispatcher = workerDispatcher,
            )
            var thrown: Throwable? = null
            try {
                failingExporter.captureSnapshot(
                    visibleEntries = entries,
                    minLevel = LogLevel.WARN,
                    isPaused = false,
                    device = device,
                    exportedAt = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
                )
            } catch (e: IOException) {
                thrown = e
            }
            assertEquals("storage unavailable", thrown?.message)

            // CancellationException is preserved, never swallowed.
            val cancellingRouting = object : RoutingRepository by delegateRouting {
                override suspend fun get(): RoutingConfig = throw CancellationException("dismissed")
            }
            val cancellingExporter = LogExporter(
                buffer = buffer,
                client = client,
                routing = cancellingRouting,
                appFilter = FakeAppFilterRepository(),
                profiles = FakeProfileRepository(),
                workDispatcher = workerDispatcher,
            )
            var cancelled = false
            try {
                cancellingExporter.captureSnapshot(
                    visibleEntries = entries,
                    minLevel = LogLevel.WARN,
                    isPaused = false,
                    device = device,
                    exportedAt = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
                )
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
        } finally {
            workerExecutor.shutdownNow()
        }
    }
}
