package ru.shapovalov.bedlam

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Waits for captured traffic to reach the fixture after Android installs the routes. */
internal suspend fun awaitFixtureTunnel(request: () -> String): String = withTimeout(12.seconds) {
    var response = ""
    while (!response.contains("bedlam-fixture-ok")) {
        response = try {
            request()
        } catch (_: IOException) {
            ""
        }
        if (!response.contains("bedlam-fixture-ok")) delay(100.milliseconds)
    }
    response
}
