package ru.shapovalov.hysteria

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.shapovalov.hysteria.api.DiagnosticResult
import ru.shapovalov.hysteria.api.DisconnectReason
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.api.HysteriaClient.LogLevel
import ru.shapovalov.hysteria.api.TunConfig
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

class HysteriaClientImplTest {

    private val defaultProtector = object : HysteriaClient.SocketProtector {
        override fun protect(fd: Int): Boolean = true
        override fun bindAndProtect(fd: Int): Boolean = true
    }

    private val unusedTunFactory = HysteriaClient.TunFactory {
        error("FakeBridge handles openTun directly unless factory failure is configured")
    }

    private fun testConfig(address: String = "vpn.example:443") =
        HysteriaConfig(server = ServerCredentials(address = address, auth = "secret"), tls = TlsOptions())

    private class FakeTunFd(
        private val fdValue: Int,
        private val onOriginalClosed: () -> Unit,
        private val onDetachedClosed: () -> Unit,
    ) : BorrowedTunFd {
        override fun detachFd(): Int = fdValue
        override fun closeOriginal() = onOriginalClosed()
        override fun closeDetached(fd: Int) = onDetachedClosed()
    }

    private class FakeSession(
        val events: NativeEventHandler,
        private val onConnect: (FakeSession) -> Unit = { it.events.onConnected(udpEnabled = true, attempt = 0) },
        private val onStartTun: (FakeSession, Int) -> Unit = { _, _ -> },
        private val onClose: (FakeSession) -> Unit = {},
    ) : NativeSession {
        val cancelCalls = AtomicInteger(0)
        val closeCalls = AtomicInteger(0)
        val startTunCalls = AtomicInteger(0)
        val stopTunCalls = AtomicInteger(0)
        val dnsCacheCalls = CopyOnWriteArrayList<Boolean>()
        val callOrder = CopyOnWriteArrayList<String>()

        override fun connect() {
            callOrder += "connect"
            onConnect(this)
        }

        override fun cancel() {
            cancelCalls.incrementAndGet()
            callOrder += "cancel"
        }

        override fun close() {
            closeCalls.incrementAndGet()
            callOrder += "close"
            onClose(this)
        }

        override fun setTCPFlowFilter(
            filter: (source: String, sourcePort: Int, destination: String, destinationPort: Int) -> Boolean,
        ) {
            callOrder += "flowFilter"
        }

        override fun setDNSCacheEnabled(enabled: Boolean) {
            dnsCacheCalls += enabled
            callOrder += "dnsCache:$enabled"
        }

        override fun startTUN(
            fd: Int,
            mtu: Int,
            inet4Prefix: String,
            inet6Prefix: String,
            ipv6Mode: String,
            dnsJson: String,
            directDnsJson: String,
        ) {
            startTunCalls.incrementAndGet()
            callOrder += "startTUN"
            onStartTun(this, fd)
        }

        override fun stopTUN() {
            stopTunCalls.incrementAndGet()
            callOrder += "stopTUN"
        }

        override fun resetConnections() = Unit
        override fun resetConnectionsKeepingDNSCache() = Unit
        override fun checkConnection() = Unit
        override val txBytes: Long = 10L
        override val rxBytes: Long = 20L
        override fun testUDP(): DiagnosticResult =
            DiagnosticResult.Error("failed via realm://tok@realm.example/room")
        override fun testDNSOverTCP(): DiagnosticResult = DiagnosticResult.Ok(10, 5, "1.1.1.1")
        override fun newLatencyProbe(): NativeLatencyProbe? = null
    }

    private class FakeBridge(
        private val sessionFactory: (NativeEventHandler) -> FakeSession,
        private val onOpenTun: ((TunConfig, HysteriaClient.TunFactory) -> BorrowedTunFd)? = null,
        private val onPrepareHook: () -> Unit = {},
    ) : NativeHysteriaBridge {
        val createdSessions = CopyOnWriteArrayList<FakeSession>()
        val openedFds = AtomicInteger(0)
        val closedOriginalFds = AtomicInteger(0)
        val closedDetachedFds = AtomicInteger(0)
        private val nextFd = AtomicInteger(100)
        @Volatile
        var logEmitter: ((String, String?, String) -> Unit)? = null

        override fun attachLogHandler(handler: (level: String, source: String?, message: String) -> Unit) {
            logEmitter = handler
        }

        override fun setMinLogLevel(level: String) = Unit
        override fun validateConfig(configJson: String) = Unit

        override fun prepareSession(
            configJson: String,
            directDnsJson: String,
            protector: HysteriaClient.SocketProtector,
            events: NativeEventHandler,
        ): NativeSession {
            onPrepareHook()
            return sessionFactory(events).also { createdSessions += it }
        }

        override fun newProfileLatencyProbe(
            configJson: String,
            directDnsJson: String,
            protector: HysteriaClient.SocketProtector,
        ): NativeLatencyProbe = object : NativeLatencyProbe {
            override fun run(endpoint: String, timeoutMs: Long): DiagnosticResult =
                DiagnosticResult.Ok(0, 1, endpoint)
            override fun cancel() = Unit
        }

        override fun openTun(tunConfig: TunConfig, factory: HysteriaClient.TunFactory): BorrowedTunFd {
            openedFds.incrementAndGet()
            return onOpenTun?.invoke(tunConfig, factory) ?: FakeTunFd(
                nextFd.incrementAndGet(),
                { closedOriginalFds.incrementAndGet() },
                { closedDetachedFds.incrementAndGet() },
            )
        }

        override fun elapsedRealtime(): Long = 1234L
        override fun currentTimeMillis(): Long = 5678L
        override fun warn(tag: String, message: String, error: Throwable?) = Unit
    }

    private fun newClient(bridge: FakeBridge): HysteriaClientImpl =
        HysteriaClientImpl(bridge, NativeLogSink(bridge), Dispatchers.IO)

    @Test
    fun `cancelling during paused dial cancels, closes once, and allows immediate restart`() = runBlocking {
        val dialEntered = CountDownLatch(1)
        val releaseDial = CountDownLatch(1)
        val attempt = AtomicInteger(0)
        val bridge = FakeBridge(
            sessionFactory = { events ->
                val n = attempt.incrementAndGet()
                FakeSession(
                    events = events,
                    onConnect = { session ->
                        if (n == 1) {
                            dialEntered.countDown()
                            releaseDial.await(5, TimeUnit.SECONDS)
                            throw CancellationException("cancelled")
                        }
                        session.events.onConnected(udpEnabled = true, attempt = 0)
                    },
                )
            },
        )
        val client = newClient(bridge)

        val job = launch(Dispatchers.Default) {
            client.start(testConfig(), TunConfig(), defaultProtector, unusedTunFactory)
        }
        assertTrue(dialEntered.await(3, TimeUnit.SECONDS))
        job.cancel()
        releaseDial.countDown()
        withTimeout(3.seconds) { job.join() }

        assertEquals(1, bridge.createdSessions.size)
        val first = bridge.createdSessions[0]
        assertTrue(first.cancelCalls.get() >= 1)
        assertEquals(1, first.closeCalls.get())
        assertInstanceOf(ConnectionState.Disconnected::class.java, client.state.value)

        // Immediate restart must succeed cleanly.
        client.start(testConfig(), TunConfig(), defaultProtector, unusedTunFactory)
        assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
        client.stop()
        assertEquals(1, bridge.createdSessions[1].closeCalls.get())
    }

    @Test
    fun `shutdown during prepareSession closes prepared handle and preserves stop reason`() = runBlocking {
        val prepareEntered = CountDownLatch(1)
        val releasePrepare = CountDownLatch(1)
        lateinit var bridge: FakeBridge
        bridge = FakeBridge(
            sessionFactory = { events -> FakeSession(events) },
            onPrepareHook = {
                prepareEntered.countDown()
                releasePrepare.await(5, TimeUnit.SECONDS)
            },
        )
        val client = newClient(bridge)

        val startJob = launch(Dispatchers.Default) {
            try {
                client.start(testConfig(), TunConfig(), defaultProtector, unusedTunFactory)
            } catch (_: CancellationException) {
            }
        }
        assertTrue(prepareEntered.await(3, TimeUnit.SECONDS))
        client.shutdown(DisconnectReason.REVOKED)
        releasePrepare.countDown()
        withTimeout(3.seconds) { startJob.join() }

        assertEquals(1, bridge.createdSessions.size)
        assertEquals(1, bridge.createdSessions.single().closeCalls.get())
        val state = assertInstanceOf(ConnectionState.Disconnected::class.java, client.state.value)
        assertEquals(DisconnectReason.REVOKED, state.reason)
    }

    @Test
    fun `repeated start and stop cycles close every session and descriptor exactly once`() = runBlocking {
        val bridge = FakeBridge(sessionFactory = { events -> FakeSession(events) })
        val client = newClient(bridge)

        repeat(6) { index ->
            client.start(
                testConfig("server-$index.example:443"),
                TunConfig(dnsCacheEnabled = index % 2 == 0),
                defaultProtector,
                unusedTunFactory,
            )
            assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
            client.stop()
            assertInstanceOf(ConnectionState.Disconnected::class.java, client.state.value)
        }

        assertEquals(6, bridge.createdSessions.size)
        assertTrue(bridge.createdSessions.all { it.closeCalls.get() == 1 })
        assertEquals(6, bridge.openedFds.get())
        assertEquals(6, bridge.closedDetachedFds.get())
        assertEquals(0, bridge.closedOriginalFds.get())
    }

    @Test
    fun `out-of-order callbacks before TUN ready do not revive stale Connected state`() = runBlocking {
        val bridge = FakeBridge(
            sessionFactory = { events ->
                FakeSession(
                    events = events,
                    onConnect = { session ->
                        // Connected fires, then Reconnecting fires before TUN finishes attaching.
                        session.events.onConnected(udpEnabled = true, attempt = 0)
                        session.events.onReconnecting(attempt = 1, reason = "transient drop")
                    },
                )
            },
        )
        val client = newClient(bridge)

        client.start(testConfig(), TunConfig(), defaultProtector, unusedTunFactory)
        val state = assertInstanceOf(ConnectionState.Reconnecting::class.java, client.state.value)
        assertEquals(1, state.attempt)

        val retiredSession = bridge.createdSessions.single()
        client.stop()
        // Retired callbacks after stop must be ignored.
        retiredSession.events.onConnected(udpEnabled = true, attempt = 2)
        assertInstanceOf(ConnectionState.Disconnected::class.java, client.state.value)
    }

    @Test
    fun `updateTun native attachment failure leaves Connecting until retry succeeds`() = runBlocking {
        val startTunAttempts = AtomicInteger(0)
        val bridge = FakeBridge(
            sessionFactory = { events ->
                FakeSession(
                    events = events,
                    onStartTun = { _, _ ->
                        if (startTunAttempts.incrementAndGet() == 2) {
                            throw IllegalStateException("native attach failed")
                        }
                    },
                )
            },
        )
        val client = newClient(bridge)
        client.start(testConfig(), TunConfig(dnsCacheEnabled = false), defaultProtector, unusedTunFactory)
        assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
        assertEquals(listOf(false), bridge.createdSessions.single().dnsCacheCalls)

        // First updateTun fails after Android established the replacement TUN.
        val failure = runCatching {
            client.updateTun(TunConfig(dnsCacheEnabled = true), unusedTunFactory)
        }.exceptionOrNull()
        assertInstanceOf(IllegalStateException::class.java, failure)
        assertEquals(ConnectionState.Connecting, client.state.value)

        // Second updateTun succeeds and restores Connected + applies dnsCacheEnabled before startTUN.
        client.updateTun(TunConfig(dnsCacheEnabled = true), unusedTunFactory)
        assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
        val session = bridge.createdSessions.single()
        assertEquals(listOf(false, true, true), session.dnsCacheCalls)
        assertEquals(3, bridge.closedDetachedFds.get())
        client.stop()
    }

    @Test
    fun `updateTun factory failure before establish keeps Connected state`() = runBlocking {
        var failOpen = false
        val bridge = FakeBridge(
            sessionFactory = { events -> FakeSession(events) },
            onOpenTun = { _, _ ->
                if (failOpen) throw IllegalStateException("establish returned null")
                FakeTunFd(101, {}, {})
            },
        )
        val client = newClient(bridge)
        client.start(testConfig(), TunConfig(), defaultProtector, unusedTunFactory)
        assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)

        failOpen = true
        val failure = runCatching { client.updateTun(TunConfig(), unusedTunFactory) }.exceptionOrNull()
        assertInstanceOf(IllegalStateException::class.java, failure)
        assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
        client.stop()
    }

    @Test
    fun `sanitizes Realm serverAddress, error states, and log replay`() = runBlocking {
        val bridge = FakeBridge(sessionFactory = { events -> FakeSession(events) })
        val client = newClient(bridge)
        val secret = "realm-super-secret"
        val dohSecret = "doh-private-path"

        client.start(
            testConfig("realm://$secret@realm.example:443/room?stun=priv"),
            TunConfig(),
            defaultProtector,
            unusedTunFactory,
        )
        val connected = assertInstanceOf(ConnectionState.Connected::class.java, client.state.value)
        assertEquals("realm://realm.example:443", connected.info.serverAddress)
        assertFalse(secret in connected.info.serverAddress)

        bridge.logEmitter?.invoke(
            "INFO",
            "dns",
            "Dialing realm://$secret@realm.example:443/room via https://dns.example/$dohSecret?k=1",
        )
        val replayed = withTimeout(2.seconds) { client.logs(LogLevel.INFO).first() }
        assertFalse(secret in replayed.message, replayed.message)
        assertFalse(dohSecret in replayed.message, replayed.message)
        assertTrue("realm://realm.example:443" in replayed.message, replayed.message)
        assertTrue("https://dns.example" in replayed.message, replayed.message)

        bridge.createdSessions.single().events.onReconnecting(
            1,
            "Failed realm://$secret@realm.example:443/room",
        )
        val reconnecting = assertInstanceOf(ConnectionState.Reconnecting::class.java, client.state.value)
        assertFalse(secret in reconnecting.reason)

        client.stop()
    }
}
