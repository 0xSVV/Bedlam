package ru.shapovalov.bedlam.core.vpn.notification

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import ru.shapovalov.bedlam.MainActivity
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.util.formatBytes
import ru.shapovalov.bedlam.core.util.formatRate
import ru.shapovalov.bedlam.core.vpn.BedlamVpnService
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.api.HysteriaClient

class VpnNotificationController(private val context: Context) {

    @Volatile
    var connectionName: String = ""

    private val alerts = ConnectionAlerts(context)
    private val rateHistory = RateHistory()
    private val sparklineRenderer = SparklineRenderer(context)
    private val postLock = Any()

    private var closed = false
    private var lastSparkline: Icon? = null
    private var lastPostedSignature: PostSignature? = null

    private val notificationManager: NotificationManager =
        requireNotNull(context.getSystemService(NotificationManager::class.java)) {
            "NotificationManager unavailable"
        }

    fun createChannels() {
        VpnNotificationChannel.Status.create(context, notificationManager)
        alerts.createChannel()
    }

    fun foregroundNotification(): Notification = synchronized(postLock) {
        closed = false
        alerts.cancelRevoked()
        val state = ConnectionState.Connecting
        val notification = buildLocked(state, HysteriaClient.TrafficStats(0, 0), 0, 0, sparklineValues = null)
        lastPostedSignature = PostSignature(
            state = state,
            title = title(),
            nightMode = context.isNightMode(),
            localeTag = currentLocaleTag(),
            txBytes = 0L,
            rxBytes = 0L,
            txRate = 0L,
            rxRate = 0L,
            sparklineActive = false,
        )
        notification
    }

    fun post(
        state: ConnectionState,
        stats: HysteriaClient.TrafficStats,
        txRate: Long,
        rxRate: Long,
    ) {
        synchronized(postLock) {
            if (closed) return
            if (!notificationManager.areNotificationsEnabled()) return

            val nightMode = context.isNightMode()
            val currentTitle = title()
            val localeTag = currentLocaleTag()

            val sparklineValues: List<Long>? = if (state is ConnectionState.Connected) {
                val now = SystemClock.elapsedRealtime()
                rateHistory.record(txRate + rxRate, now)
                rateHistory.snapshot(now)
            } else {
                null
            }
            val sparklineActive = sparklineValues?.any { it > 0L } == true

            val signature = PostSignature(
                state = state,
                title = currentTitle,
                nightMode = nightMode,
                localeTag = localeTag,
                txBytes = if (state is ConnectionState.Connected) stats.txBytes else 0L,
                rxBytes = if (state is ConnectionState.Connected) stats.rxBytes else 0L,
                txRate = if (state is ConnectionState.Connected) txRate else 0L,
                rxRate = if (state is ConnectionState.Connected) rxRate else 0L,
                sparklineActive = sparklineActive,
            )
            // Skip redundant Binder IPC + bitmap serialization when neither state, stats,
            // locale, theme, nor sparkline changed (e.g. Connecting/Reconnecting ticks or flat idle).
            if (!sparklineActive && signature == lastPostedSignature) return

            val notification = buildLocked(state, stats, txRate, rxRate, sparklineValues)
            lastPostedSignature = signature
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    fun cancel() {
        synchronized(postLock) {
            closed = true
            clearSparklineLocked()
            lastPostedSignature = null
            notificationManager.cancel(NOTIFICATION_ID)
        }
    }

    fun cancelReconnectWarning() {
        alerts.cancelReconnectTimeout()
    }

    fun postReconnectTimeoutWarning() {
        alerts.postReconnectTimeout(title())
    }

    fun postRevokedWarning() {
        alerts.postRevoked(title())
    }

    fun postStoppedAlert(reason: String) {
        alerts.postStopped(reason)
    }

    fun cancelStoppedAlert() {
        alerts.cancelStopped()
    }

    private fun buildLocked(
        state: ConnectionState,
        stats: HysteriaClient.TrafficStats,
        txRate: Long,
        rxRate: Long,
        sparklineValues: List<Long>?,
    ): Notification {
        val builder = Notification.Builder(context, VpnNotificationChannel.Status.id)
            .setContentTitle(title())
            .setSmallIcon(R.drawable.ic_stat_bedlam)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openAppIntent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        applyStateLocked(builder, state, stats, txRate, rxRate, sparklineValues)
        return builder.build()
    }

    private fun applyStateLocked(
        builder: Notification.Builder,
        state: ConnectionState,
        stats: HysteriaClient.TrafficStats,
        txRate: Long,
        rxRate: Long,
        sparklineValues: List<Long>?,
    ) {
        when (state) {
            is ConnectionState.Connecting -> {
                clearSparklineLocked()
                builder.setContentText(context.getString(R.string.notification_state_connecting))
                builder.addAction(stopAction())
            }

            is ConnectionState.Connected -> {
                val values = sparklineValues ?: run {
                    val now = SystemClock.elapsedRealtime()
                    rateHistory.record(txRate + rxRate, now)
                    rateHistory.snapshot(now)
                }
                runCatching {
                    sparklineRenderer.render(values, context.isNightMode())
                }.getOrNull()?.let { bitmap ->
                    val icon = Icon.createWithBitmap(bitmap)
                    lastSparkline = icon
                    builder.setLargeIcon(icon)
                }
                val rateLine = context.getString(
                    R.string.notification_traffic_rate,
                    context.formatRate(txRate),
                    context.formatRate(rxRate),
                )
                val sessionLine = context.getString(
                    R.string.notification_detail_session,
                    context.formatBytes(stats.txBytes),
                    context.formatBytes(stats.rxBytes),
                )
                val serverLine = context.getString(
                    if (state.info.udpEnabled) {
                        R.string.notification_detail_server_udp
                    } else {
                        R.string.notification_detail_server
                    },
                    state.info.serverAddress,
                )
                builder.setContentText(rateLine)
                builder.setStyle(
                    Notification.BigTextStyle()
                        .bigText(listOf(rateLine, sessionLine, serverLine).joinToString("\n")),
                )
                val elapsedConnectedMs =
                    (SystemClock.elapsedRealtime() - state.connectedSinceElapsedRealtime).coerceAtLeast(0L)
                builder.setWhen(System.currentTimeMillis() - elapsedConnectedMs)
                builder.setShowWhen(true)
                builder.setUsesChronometer(true)
                builder.addAction(reconnectAction())
                builder.addAction(stopAction())
            }

            is ConnectionState.Reconnecting -> {
                lastSparkline?.let { builder.setLargeIcon(it) }
                builder.setContentText(
                    context.getString(R.string.notification_state_reconnecting, state.attempt),
                )
                builder.setSubText(state.reason)
                builder.addAction(reconnectAction())
                builder.addAction(stopAction())
            }

            is ConnectionState.Error -> {
                clearSparklineLocked()
                builder.setContentText(
                    context.getString(R.string.notification_state_error, state.message),
                )
                builder.addAction(reconnectAction())
                builder.addAction(stopAction())
            }

            is ConnectionState.Disconnected -> {
                clearSparklineLocked()
                builder.setContentText(context.getString(R.string.notification_state_disconnected))
                builder.addAction(stopAction())
            }
        }
    }

    private fun clearSparklineLocked() {
        rateHistory.clear()
        lastSparkline = null
    }

    private fun Context.isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun currentLocaleTag(): String =
        context.resources.configuration.locales.toLanguageTags()

    private fun title(): String =
        if (connectionName.isNotEmpty()) {
            context.getString(R.string.notification_title_named, connectionName)
        } else {
            context.getString(R.string.notification_title)
        }

    private val openAppIntent: PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        PendingIntent.FLAG_IMMUTABLE,
    )

    private val stopPendingIntent: PendingIntent = servicePendingIntent(REQ_STOP, BedlamVpnService.ACTION_STOP)

    private val reconnectPendingIntent: PendingIntent =
        servicePendingIntent(REQ_RECONNECT, BedlamVpnService.ACTION_RECONNECT)

    private fun stopAction(): Notification.Action = Notification.Action.Builder(
        Icon.createWithResource(context, R.drawable.ic_stop),
        context.getString(R.string.action_disconnect),
        stopPendingIntent,
    ).build()

    private fun reconnectAction(): Notification.Action = Notification.Action.Builder(
        Icon.createWithResource(context, R.drawable.ic_refresh),
        context.getString(R.string.action_reconnect),
        reconnectPendingIntent,
    ).build()

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent =
        PendingIntent.getService(
            context,
            requestCode,
            Intent(context, BedlamVpnService::class.java).apply { this.action = action },
            PendingIntent.FLAG_IMMUTABLE,
        )

    private data class PostSignature(
        val state: ConnectionState,
        val title: String,
        val nightMode: Boolean,
        val localeTag: String,
        val txBytes: Long,
        val rxBytes: Long,
        val txRate: Long,
        val rxRate: Long,
        val sparklineActive: Boolean,
    )

    companion object {
        const val NOTIFICATION_ID = 1
        private const val REQ_STOP = 1
        private const val REQ_RECONNECT = 2
    }
}
