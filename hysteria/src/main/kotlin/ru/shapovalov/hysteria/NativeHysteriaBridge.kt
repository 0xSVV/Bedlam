package ru.shapovalov.hysteria

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import golib.EventHandler
import golib.Golib
import golib.LatencyProbe
import golib.LogHandler
import golib.Session
import golib.TestResult
import ru.shapovalov.hysteria.api.DiagnosticResult
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.api.TunConfig
import ru.shapovalov.hysteria.api.sanitizeEndpointLabels

internal interface NativeHysteriaBridge {
    fun attachLogHandler(handler: (level: String, source: String?, message: String) -> Unit)
    fun setMinLogLevel(level: String)
    fun validateConfig(configJson: String)
    fun prepareSession(
        configJson: String,
        directDnsJson: String,
        protector: HysteriaClient.SocketProtector,
        events: NativeEventHandler,
    ): NativeSession
    fun newProfileLatencyProbe(
        configJson: String,
        directDnsJson: String,
        protector: HysteriaClient.SocketProtector,
    ): NativeLatencyProbe
    fun openTun(tunConfig: TunConfig, factory: HysteriaClient.TunFactory): BorrowedTunFd
    fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    fun currentTimeMillis(): Long = System.currentTimeMillis()
    fun warn(tag: String, message: String, error: Throwable? = null) {
        if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
    }
}

internal interface NativeEventHandler {
    fun onConnected(udpEnabled: Boolean, attempt: Int)
    fun onReconnecting(attempt: Int, reason: String)
    fun onDisconnected(reason: String)
}

internal interface BorrowedTunFd {
    fun detachFd(): Int
    fun closeOriginal()
    fun closeDetached(fd: Int)
}

internal interface NativeSession {
    fun connect()
    fun cancel()
    fun close()
    fun setTCPFlowFilter(filter: (source: String, sourcePort: Int, destination: String, destinationPort: Int) -> Boolean)
    fun setDNSCacheEnabled(enabled: Boolean)
    fun startTUN(
        fd: Int,
        mtu: Int,
        inet4Prefix: String,
        inet6Prefix: String,
        ipv6Mode: String,
        dnsJson: String,
        directDnsJson: String,
    )
    fun stopTUN()
    fun resetConnections()
    fun resetConnectionsKeepingDNSCache()
    fun checkConnection()
    val txBytes: Long
    val rxBytes: Long
    fun testUDP(): DiagnosticResult
    fun testDNSOverTCP(): DiagnosticResult
    fun newLatencyProbe(): NativeLatencyProbe?
}

internal interface NativeLatencyProbe {
    fun run(endpoint: String, timeoutMs: Long): DiagnosticResult
    fun cancel()
}

internal object GolibNativeBridge : NativeHysteriaBridge {
    override fun attachLogHandler(handler: (level: String, source: String?, message: String) -> Unit) {
        Golib.setLogHandler(LogHandler { level, source, message -> handler(level, source, message) })
    }

    override fun setMinLogLevel(level: String) {
        Golib.setMinLogLevel(level)
    }

    override fun validateConfig(configJson: String) {
        Golib.validateConfig(configJson)
    }

    override fun prepareSession(
        configJson: String,
        directDnsJson: String,
        protector: HysteriaClient.SocketProtector,
        events: NativeEventHandler,
    ): NativeSession {
        val raw = Golib.prepareSession(
            configJson,
            directDnsJson,
            object : golib.FdProtector {
                override fun protect(fd: Int): Boolean = protector.protect(fd)
                override fun bindAndProtect(fd: Int): Boolean = protector.bindAndProtect(fd)
            },
            object : EventHandler {
                override fun onConnected(udpEnabled: Boolean, attempt: Int) = events.onConnected(udpEnabled, attempt)
                override fun onReconnecting(attempt: Int, reason: String) = events.onReconnecting(attempt, reason)
                override fun onDisconnected(reason: String) = events.onDisconnected(reason)
            },
        )
        return GolibNativeSession(raw)
    }

    override fun newProfileLatencyProbe(
        configJson: String,
        directDnsJson: String,
        protector: HysteriaClient.SocketProtector,
    ): NativeLatencyProbe {
        val raw = Golib.newProfileLatencyProbe(
            configJson,
            directDnsJson,
            object : golib.FdProtector {
                override fun protect(fd: Int): Boolean = protector.protect(fd)
                override fun bindAndProtect(fd: Int): Boolean = protector.bindAndProtect(fd)
            },
        )
        return GolibNativeLatencyProbe(raw)
    }

    override fun openTun(tunConfig: TunConfig, factory: HysteriaClient.TunFactory): BorrowedTunFd {
        val pfd = factory.create(tunConfig)
        return object : BorrowedTunFd {
            override fun detachFd(): Int = pfd.detachFd()
            override fun closeOriginal() = pfd.close()
            override fun closeDetached(fd: Int) = ParcelFileDescriptor.adoptFd(fd).close()
        }
    }
}

private class GolibNativeSession(private val raw: Session) : NativeSession {
    override fun connect() = raw.connect()
    override fun cancel() = raw.cancel()
    override fun close() = raw.close()
    override fun setTCPFlowFilter(
        filter: (source: String, sourcePort: Int, destination: String, destinationPort: Int) -> Boolean,
    ) = raw.setTCPFlowFilter { source, sourcePort, destination, destinationPort ->
        filter(source, sourcePort, destination, destinationPort)
    }
    override fun setDNSCacheEnabled(enabled: Boolean) = raw.setDNSCacheEnabled(enabled)
    override fun startTUN(
        fd: Int,
        mtu: Int,
        inet4Prefix: String,
        inet6Prefix: String,
        ipv6Mode: String,
        dnsJson: String,
        directDnsJson: String,
    ) = raw.startTUN(fd, mtu, inet4Prefix, inet6Prefix, ipv6Mode, dnsJson, directDnsJson)
    override fun stopTUN() = raw.stopTUN()
    override fun resetConnections() = raw.resetConnections()
    override fun resetConnectionsKeepingDNSCache() = raw.resetConnectionsKeepingDNSCache()
    override fun checkConnection() = raw.checkConnection()
    override val txBytes: Long get() = raw.txBytes
    override val rxBytes: Long get() = raw.rxBytes
    override fun testUDP(): DiagnosticResult = raw.testUDP().toDiagnosticResult()
    override fun testDNSOverTCP(): DiagnosticResult = raw.testDNSOverTCP().toDiagnosticResult()
    override fun newLatencyProbe(): NativeLatencyProbe? = raw.newLatencyProbe()?.let(::GolibNativeLatencyProbe)
}

private class GolibNativeLatencyProbe(private val raw: LatencyProbe) : NativeLatencyProbe {
    override fun run(endpoint: String, timeoutMs: Long): DiagnosticResult =
        raw.run(endpoint, timeoutMs).toDiagnosticResult()
    override fun cancel() = raw.cancel()
}

private fun TestResult.toDiagnosticResult(): DiagnosticResult =
    if (ok) {
        DiagnosticResult.Ok(bytes = bytes, rttMillis = elapsedMs, target = detail)
    } else {
        DiagnosticResult.Error(sanitizeEndpointLabels(error))
    }
