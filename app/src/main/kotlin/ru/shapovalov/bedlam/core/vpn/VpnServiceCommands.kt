package ru.shapovalov.bedlam.core.vpn

/**
 * Command delivery and foreground release both run on the main thread. A replacement
 * can already own the notification while it waits for the old native session to close.
 */
internal class VpnServiceCommands(
    private val stopSelfResult: (Int) -> Boolean,
    private val clearForeground: () -> Unit,
) {
    @Volatile
    var latestStartId: Int = 0
        private set

    fun received(startId: Int) {
        latestStartId = startId
    }

    fun finishStop(startId: Int) {
        if (latestStartId == startId && stopSelfResult(startId)) {
            clearForeground()
        }
    }
}
