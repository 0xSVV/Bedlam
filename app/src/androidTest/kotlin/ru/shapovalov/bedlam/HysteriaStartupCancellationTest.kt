package ru.shapovalov.bedlam

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.HysteriaClientImpl
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.config.HysteriaConfig
import ru.shapovalov.hysteria.config.ServerCredentials
import ru.shapovalov.hysteria.config.TlsOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class HysteriaStartupCancellationTest {
    @Test
    fun cancelledNativeStartupAllowsAnotherConnection() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                "android.permission.ACCESS_LOCAL_NETWORK",
            )
        }
        val client = HysteriaClientImpl()
        val config = HysteriaConfig(
            server = ServerCredentials("10.0.2.2:18443", "bedlam-1.7.0-fixture"),
            tls = TlsOptions(tlsInsecure = true),
        )
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val delayedProtector = object : HysteriaClient.SocketProtector {
            override fun protect(fd: Int): Boolean {
                entered.countDown()
                return release.await(5, TimeUnit.SECONDS)
            }

            override fun bindAndProtect(fd: Int): Boolean = true
        }
        val start = launch(Dispatchers.IO) {
            client.start(config, protector = delayedProtector, tun = { error("Cancelled startup reached the TUN") })
        }
        try {
            assertTrue("Go must reach socket protection", entered.await(4, TimeUnit.SECONDS))
            start.cancel()
            release.countDown()
            withTimeout(4.seconds) { start.join() }
            assertTrue("Client remained in ${client.state.value}", client.state.value is ConnectionState.Disconnected)

            val localProtector = object : HysteriaClient.SocketProtector {
                override fun protect(fd: Int): Boolean = true
                override fun bindAndProtect(fd: Int): Boolean = true
            }
            val reachedTun = IllegalStateException("Replacement startup reached the TUN")
            val failure = withTimeout(8.seconds) {
                runCatching { client.start(config, protector = localProtector, tun = { throw reachedTun }) }
                    .exceptionOrNull()
            }
            assertEquals(reachedTun, failure)
        } finally {
            release.countDown()
            start.cancel()
            client.stop()
        }
    }
}
