package ru.shapovalov.bedlam.core.vpn

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.shapovalov.bedlam.BedlamApplication
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.appfilter.domain.repository.AppFilterRepository
import ru.shapovalov.bedlam.core.log.AppLog
import ru.shapovalov.bedlam.core.power.domain.model.AlwaysOnVpnState
import ru.shapovalov.bedlam.core.power.domain.repository.PowerReliabilityRepository
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.repository.ProfileRepository
import ru.shapovalov.bedlam.core.routing.data.SystemDnsProvider
import ru.shapovalov.bedlam.core.routing.domain.model.RoutePlan
import ru.shapovalov.bedlam.core.routing.domain.repository.RoutingRepository
import ru.shapovalov.bedlam.core.routing.domain.usecase.BuildRoutePlanUseCase
import ru.shapovalov.bedlam.core.routing.engine.RoutePlanApplier
import ru.shapovalov.bedlam.core.util.suspendRunCatching
import ru.shapovalov.bedlam.core.vpn.notification.VpnNotificationController
import ru.shapovalov.bedlam.di.injected
import ru.shapovalov.hysteria.ConnectionState
import ru.shapovalov.hysteria.isActiveTunnel
import ru.shapovalov.hysteria.api.DisconnectReason
import ru.shapovalov.hysteria.api.HysteriaClient
import ru.shapovalov.hysteria.api.TunConfig
import ru.shapovalov.hysteria.api.sanitizeEndpointLabels
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("VpnServicePolicy")
class BedlamVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client: HysteriaClient by injected { hysteriaClient }
    private val appLog: AppLog by injected { appLog }
    private val buildRoutePlan: BuildRoutePlanUseCase by injected { buildRoutePlan }
    private val routePlanApplier: RoutePlanApplier by injected { routePlanApplier }
    private val systemDnsProvider: SystemDnsProvider by injected { systemDnsProvider }
    private val routingRepository: RoutingRepository by injected { routingRepository }
    private val appFilterRepository: AppFilterRepository by injected { appFilterRepository }
    private val profileRepository: ProfileRepository by injected { profileRepository }
    private val runtimeStateRepository: VpnRuntimeStateRepository by injected {
        vpnRuntimeStateRepository
    }
    private val vpnSessionCoordinator: VpnSessionCoordinator by injected {
        vpnSessionCoordinator
    }
    private val powerReliabilityRepository: PowerReliabilityRepository by injected {
        powerReliabilityRepository
    }

    private lateinit var notifications: VpnNotificationController
    private val selfStopReporter: SelfStopReporter by lazy {
        SelfStopReporter(appLog, runtimeStateRepository) { notifications.postStoppedAlert(it) }
    }
    private val selfStopLock = Any()
    private var networkObserver: UnderlyingNetworkObserver? = null
    private var notificationJob: Job? = null
    private var runtimeHeartbeatJob: Job? = null
    private var livenessKickJob: Job? = null
    private var connectHapticJob: Job? = null

    private val nativeUnavailable: Boolean
        get() = (application as BedlamApplication).nativeLoadError != null

    @Volatile
    private var startJob: Job? = null
    private val lifecycleMutex = Mutex()
    private val stopRevision = AtomicLong()
    @Volatile private var routeUpdates: RouteUpdates? = null
    private var routeUpdateJob: Job? = null
    private var appliedNetworkRevision = 0L
    private var reconnectWatchdogJob: Job? = null

    @Volatile
    private var reconnectTimeoutJob: Job? = null
    private var settingsWatcherJob: Job? = null
    private var profileWatcherJob: Job? = null

    @Volatile
    private var currentRoutePlan: RoutePlan? = null

    @Volatile
    private var connectionName: String = ""

    @Volatile
    private var lastAlwaysOnVpnState: AlwaysOnVpnState? = null

    @Volatile
    private var lastAlwaysOnVpnStateWriteMillis: Long = 0L

    @Volatile
    private var stopWasRequested: Boolean = false

    private val commands = VpnServiceCommands(::stopSelfResult, ::clearForegroundNotification)

    private val serviceEpoch: Long = System.currentTimeMillis()

    override fun onCreate() {
        super.onCreate()
        notifications = VpnNotificationController(this)
        notifications.createChannels()
        scheduleAlwaysOnVpnStateUpdate()
    }

    override fun onRevoke() {
        appLog.warn(AppLog.SOURCE_VPN, REVOKED_LOG_LINE)
        notifications.postRevokedWarning()
        stop(DisconnectReason.REVOKED)
    }

    override fun onDestroy() {
        if (!nativeUnavailable) {
            persistUnexpectedDestroyIfNeeded()
        }
        startJob?.cancel()
        notificationJob?.cancel()
        runtimeHeartbeatJob?.cancel()
        reconnectWatchdogJob?.cancel()
        reconnectTimeoutJob?.cancel()
        settingsWatcherJob?.cancel()
        routeUpdateJob?.cancel()
        profileWatcherJob?.cancel()
        livenessKickJob?.cancel()
        connectHapticJob?.cancel()
        networkObserver?.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (::notifications.isInitialized) {
            notifications.cancelReconnectWarning()
        }
        if (!nativeUnavailable) {
            client.shutdown()
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (nativeUnavailable) return
        if (!stopWasRequested && client.state.value.isActiveTunnel) {
            scope.launch {
                runtimeStateRepository.markInterrupted(serviceEpoch, "Task removed")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        commands.received(startId)
        if (nativeUnavailable) {
            startAsForeground()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stop(requestId = intent.getStringExtra(EXTRA_STOP_REQUEST_ID), startId = startId)
                return START_NOT_STICKY
            }

            ACTION_RECONNECT -> {
                appLog.info(AppLog.SOURCE_VPN, "Reconnect requested")
                if (stopWasRequested || client.stats() == null) {
                    Log.i(TAG, "Reconnect requested with no active session; stopping")
                    stop(startId = startId)
                    return START_NOT_STICKY
                }
                scope.launch {
                    suspendRunCatching { client.resetConnections() }
                        .onFailure { Log.w(TAG, "resetConnections failed", it) }
                }
                return START_REDELIVER_INTENT
            }
        }

        if (startJob?.isActive == true && !stopWasRequested) {
            Log.i(TAG, "Ignoring VPN start while startup is already in progress")
            return START_REDELIVER_INTENT
        }

        if (!client.state.value.isActiveTunnel) {
            connectionName = sanitizeEndpointLabels(intent?.getStringExtra(EXTRA_PROFILE_NAME).orEmpty())
            notifications.connectionName = connectionName
        }

        if (!startAsForeground()) {
            stopOnItsOwn(SelfStop.ForegroundRefused, startId)
            return START_NOT_STICKY
        }
        notifications.cancelStoppedAlert()

        scheduleAlwaysOnVpnStateUpdate()
        val userInitiated = intent?.getBooleanExtra(EXTRA_USER_INITIATED, false) == true
        val vibrateOnConnect = vibratesOnConnect(userInitiated, flags)
        val requestedStopRevision = stopRevision.get()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            lifecycleMutex.withLock {
                // Several starts can queue behind a native stop. Only the latest
                // accepted job may act on the foreground notification or tunnel.
                val owner = currentCoroutineContext()[Job]
                val isCurrent = withContext(Dispatchers.Main.immediate) {
                    if (stopRevision.get() != requestedStopRevision || startJob !== owner) {
                        false
                    } else {
                        stopWasRequested = false
                        true
                    }
                }
                if (!isCurrent) return@withLock
                if (client.state.value.isActiveTunnel) {
                    Log.i(TAG, "Ignoring VPN start while tunnel is active")
                    return@withLock
                }
                val requestedId = intent?.getStringExtra(EXTRA_PROFILE_ID)
                val expectedStopId = intent?.getStringExtra(EXTRA_STOP_REQUEST_ID)
                if (expectedStopId != null) {
                    // A later disconnect can arrive after the caller checked but before
                    // Android delivers this start. Validate again under the lifecycle lock.
                    val runtime = try {
                        runtimeStateRepository.snapshot()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        stopOnItsOwnLocked(SelfStop.StartupFailure(e))
                        return@withLock
                    }
                    val redelivered = flags and START_FLAG_REDELIVERY != 0 &&
                        runtime.expectsActiveTunnel && runtime.profileId == requestedId &&
                        runtime.stopRequestId == expectedStopId
                    if (!runtime.canRestartAfter(expectedStopId) && !redelivered) {
                        withContext(Dispatchers.Main.immediate) {
                            stopWasRequested = true
                            commands.finishStop(commands.latestStartId)
                        }
                        return@withLock
                    }
                }
                val request = try {
                    profileRepository.profileForStart(requestedId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    stopOnItsOwnLocked(SelfStop.StartupFailure(e))
                    return@withLock
                }
                if (request == null) {
                    stopOnItsOwnLocked(SelfStop.NoActiveProfile)
                    return@withLock
                }

                updateConnectionName(request.name)
                val updates = RouteUpdates()
                routeUpdates = updates
                startNetworkObserver(updates)
                runtimeStateRepository.markStarting(
                    serviceEpoch = serviceEpoch,
                    profileId = request.id,
                    profileName = connectionName,
                    expectedStopId = expectedStopId,
                )
                startNotificationLoop()
                startRuntimeHeartbeat()
                startReconnectWatchdog()
                startLivenessKick()
                if (vibrateOnConnect) startConnectHaptic()
                startProfileWatcher(request.id, updates)
                appLog.info(AppLog.SOURCE_VPN, "Starting the tunnel for $connectionName")
                launchTunnel(request.id, updates)
            }
        }
        startJob = job
        job.start()
        return START_REDELIVER_INTENT
    }

    private suspend fun launchTunnel(profileId: String, updates: RouteUpdates) {
        try {
            while (!stopWasRequested) {
                val selection = withTimeoutOrNull(INITIAL_NETWORK_SELECTION_TIMEOUT_MS) {
                    updates.selection.first { it.network != null }
                } ?: error("No usable underlying network is available for protected tunnel sockets")
                val network = checkNotNull(selection.network)
                val plan = buildRoutePlan(systemDnsProvider.directDnsServers(network))
                // Network selection can suspend for seconds. Never dial an old intent's
                // credentials after the profile was deleted, edited, or switched.
                val profile = profileRepository.profileForStart(profileId)
                currentCoroutineContext().ensureActive()
                if (stopWasRequested) return
                if (profile == null) {
                    stopOnItsOwnLocked(SelfStop.NoActiveProfile)
                    return
                }
                lateinit var policy: AppliedAppPolicy
                try {
                    client.start(
                        config = profile.config,
                        tunConfig = plan.toTunConfig(),
                        protector = object : HysteriaClient.SocketProtector {
                            override fun protect(fd: Int): Boolean = this@BedlamVpnService.protect(fd)
                            override fun bindAndProtect(fd: Int): Boolean = this@BedlamVpnService.bindAndProtect(fd, requireUnderlyingNetwork = true)
                        },
                        tun = { tunConfig ->
                            if (updates.selection.value != selection) throw UnderlyingNetworkChanged()
                            val established = establishTun(network, plan, tunConfig)
                            policy = established.policy
                            established.descriptor
                        },
                        flowFilter = VpnTcpFlowFilter(this),
                    )
                } catch (_: UnderlyingNetworkChanged) {
                    continue
                }
                if (stopWasRequested) return
                currentRoutePlan = plan
                appliedNetworkRevision = selection.revision
                vpnSessionCoordinator.recordPolicyApplied(policy)
                watchRouteUpdates(updates)
                return
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "VPN startup failed", e)
            stopOnItsOwnLocked(SelfStop.StartupFailure(e))
        }
    }

    private fun RoutePlan.toTunConfig(): TunConfig =
        TunConfig(
            mtu = mtu,
            ipv6Mode = when (ipv6Mode) {
                ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode.Disabled -> ru.shapovalov.hysteria.api.Ipv6Mode.Disabled
                ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode.BypassOnly -> ru.shapovalov.hysteria.api.Ipv6Mode.BypassOnly
                ru.shapovalov.bedlam.core.routing.domain.model.Ipv6Mode.Enabled -> ru.shapovalov.hysteria.api.Ipv6Mode.Enabled
            },
            dns = dnsUpstream,
            directDns = directDns,
            dnsCacheEnabled = dnsCacheEnabled,
        )

    private fun startProfileWatcher(profileId: String, owner: RouteUpdates) {
        profileWatcherJob?.cancel()
        profileWatcherJob = scope.launch {
            profileRepository.observe(profileId)
                .map { it?.name }
                .distinctUntilChanged()
                .collect { name ->
                    // Room may finish deleting after the editor has already been disposed.
                    // Only the service that still owns this profile may stop its session.
                    withContext(Dispatchers.Main.immediate) {
                        if (routeUpdates !== owner || stopWasRequested) return@withContext
                        if (name == null) stop() else updateConnectionName(name)
                    }
                }
        }
    }

    @OptIn(FlowPreview::class)
    private fun watchRouteUpdates(updates: RouteUpdates) {
        settingsWatcherJob = scope.launch {
            combine(
                routingRepository.observe(),
                appFilterRepository.observe(),
            ) { _, _ -> }
                .debounce(SETTINGS_REAPPLY_DEBOUNCE_MS.milliseconds)
                .collect { updates.pending.trySend(Unit) }
        }
        routeUpdateJob = scope.launch {
            for (event in updates.pending) {
                lifecycleMutex.withLock {
                    if (!stopWasRequested && routeUpdates === updates && client.state.value.isActiveTunnel) {
                        applyLatestRoutePlan(updates)
                    }
                }
            }
        }
    }

    private suspend fun applyLatestRoutePlan(updates: RouteUpdates) {
        val previous = currentRoutePlan ?: return
        repeat(TUN_REAPPLY_ATTEMPTS) { attempt ->
            if (stopWasRequested || !client.state.value.isActiveTunnel) return
            val selection = updates.selection.value
            val networkChanged = selection.revision != appliedNetworkRevision
            val network = selection.network
            if (network == null && !updates.tunDetached) {
                // Keep capturing traffic, but retire the lost transport now instead
                // of showing Connected until the next QUIC timeout or new flow.
                if (networkChanged && client.state.value is ConnectionState.Connected) {
                    appliedNetworkRevision = selection.revision
                    resetForNetworkChange()
                }
                return
            }
            var policy: AppliedAppPolicy? = null
            try {
                checkNotNull(network) { "Underlying network lost during TUN replacement" }
                val plan = buildRoutePlan(systemDnsProvider.directDnsServers(network))
                val needsInterface = networkChanged || updates.tunDetached ||
                    plan.copy(dnsCacheEnabled = previous.dnsCacheEnabled) != previous
                if (needsInterface) {
                    client.updateTun(plan.toTunConfig()) { tunConfig ->
                        if (updates.selection.value != selection) throw UnderlyingNetworkChanged()
                        val established = establishTun(network, plan, tunConfig)
                        updates.tunDetached = true
                        policy = established.policy
                        established.descriptor
                    }
                    updates.tunDetached = false
                } else if (plan.dnsCacheEnabled != previous.dnsCacheEnabled) {
                    client.setDnsCacheEnabled(plan.dnsCacheEnabled)
                }
                if (stopWasRequested) return
                currentRoutePlan = plan
                appliedNetworkRevision = selection.revision
                policy?.let(vpnSessionCoordinator::recordPolicyApplied)
            } catch (_: UnderlyingNetworkChanged) {
                updates.pending.trySend(Unit)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt + 1 < TUN_REAPPLY_ATTEMPTS) {
                    Log.w(TAG, "TUN reapply failed; retrying", e)
                    delay(TUN_REAPPLY_RETRY_DELAY_MS)
                    return@repeat
                }
                Log.e(TAG, "TUN reapply failed (previous interface replaced=${updates.tunDetached})", e)
                stopOnItsOwn(SelfStop.ReapplyFailure(e))
                return
            }
            if (networkChanged) resetForNetworkChange()
            return
        }
    }

    private suspend fun resetForNetworkChange() {
        suspendRunCatching { client.resetAfterNetworkChange() }
            .onFailure { Log.w(TAG, "Network change reset failed", it) }
        if (!stopWasRequested) vpnSessionCoordinator.recordNetworkChanged()
    }

    private fun establishTun(network: Network, plan: RoutePlan, tunConfig: TunConfig): EstablishedTun {
        val builder = Builder()
            .setSession(connectionName.ifEmpty { getString(R.string.vpn_session_default) })
            .setMtu(tunConfig.mtu)
            // On Android 10+, setMetered(false) causes the VPN to inherit meteredness
            // from its underlyingNetworks rather than forcing metered on Wi-Fi.
            .setMetered(false)
            .setUnderlyingNetworks(arrayOf(network))
            .addAddress(TunConfig.IPV4_ADDRESS, TunConfig.IPV4_PREFIX_LENGTH)
            .addAddress(TunConfig.IPV6_ADDRESS, TunConfig.IPV6_PREFIX_LENGTH)
        val appliedPolicy = routePlanApplier.apply(plan, builder)
        val pfd = builder.establish()
            ?: throw IllegalStateException("VpnService.establish() returned null")
        return EstablishedTun(pfd, appliedPolicy)
    }

    private fun stop(
        reason: DisconnectReason = DisconnectReason.USER,
        requestId: String? = null,
        startId: Int = commands.latestStartId,
    ) {
        scope.launch(Dispatchers.Main.immediate) {
            val revision = stopRevision.incrementAndGet()
            stopWasRequested = true
            startJob?.cancel()
            routeUpdateJob?.cancel()
            if (reason == DisconnectReason.USER) appLog.info(AppLog.SOURCE_VPN, "Disconnect requested")
            lifecycleMutex.withLock {
                if (stopRevision.get() != revision) return@withLock
                cancelActiveJobs()
                runtimeStateRepository.markStopping(serviceEpoch, reason.name, requestId)
                suspendRunCatching { client.stop(reason) }
                    .onFailure { Log.w(TAG, "client.stop failed", it) }
                runtimeStateRepository.markStopped(reason.name)
                val actor = when (reason) {
                    DisconnectReason.USER -> StopActor.User
                    DisconnectReason.REVOKED -> StopActor.Revoked
                    else -> StopActor.System
                }
                vpnSessionCoordinator.recordStopped(actor)
                finishStop(startId)
            }
        }
    }

    // A newer command can already have called startForeground while waiting for
    // lifecycleMutex. Check ownership and release on the same thread that receives it.
    private suspend fun finishStop(startId: Int) = withContext(Dispatchers.Main.immediate) {
        commands.finishStop(startId)
    }

    private fun stopOnItsOwn(stop: SelfStop, startId: Int = commands.latestStartId) {
        if (!claimSelfStop()) return
        val revision = stopRevision.incrementAndGet()
        val pendingStart = startJob
        pendingStart?.cancel()
        routeUpdateJob?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            lifecycleMutex.withLock {
                if (stopRevision.get() != revision) return@withLock
                stopOnItsOwnLocked(stop, startId)
            }
        }
    }

    private suspend fun stopOnItsOwnLocked(
        stop: SelfStop,
        claimedStartId: Int? = null,
    ) {
        val startId = claimedStartId ?: withContext(Dispatchers.Main.immediate) {
            if (!claimSelfStop()) return@withContext null
            stopRevision.incrementAndGet()
            commands.latestStartId
        } ?: return
        cancelActiveJobs()
        selfStopReporter.report(stop)
        vpnSessionCoordinator.recordStopped(StopActor.Error)
        suspendRunCatching { client.closeSession() }
            .onFailure { Log.w(TAG, "client.closeSession failed", it) }
        finishStop(startId)
    }

    private fun claimSelfStop(): Boolean = synchronized(selfStopLock) {
        if (stopWasRequested) return false
        stopWasRequested = true
        true
    }

    private suspend fun cancelActiveJobs() {
        routeUpdates?.pending?.close()
        routeUpdates = null
        routeUpdateJob?.cancel()
        routeUpdateJob = null
        currentRoutePlan = null
        settingsWatcherJob?.cancel()
        settingsWatcherJob = null
        profileWatcherJob?.cancel()
        profileWatcherJob = null
        reconnectTimeoutJob?.cancel()
        reconnectTimeoutJob = null
        notificationJob?.cancelAndJoin()
        notificationJob = null
        runtimeHeartbeatJob?.cancelAndJoin()
        runtimeHeartbeatJob = null
        reconnectWatchdogJob?.cancel()
        reconnectWatchdogJob = null
        livenessKickJob?.cancel()
        livenessKickJob = null
        connectHapticJob?.cancel()
        connectHapticJob = null
        networkObserver?.stop()
        networkObserver = null
    }

    private fun clearForegroundNotification() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifications.cancelReconnectWarning()
        notifications.cancel()
    }

    private fun startAsForeground(): Boolean {
        val notification = notifications.foregroundNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    VpnNotificationController.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(VpnNotificationController.NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Foreground start was rejected", e)
            false
        }
    }

    private fun startNetworkObserver(updates: RouteUpdates) {
        if (networkObserver != null) return
        networkObserver = UnderlyingNetworkObserver(
            context = this,
            scope = scope,
            onAvailable = onAvailable@{ network ->
                if (routeUpdates !== updates) return@onAvailable
                updates.selection.update { NetworkSelection(network, it.revision + 1L) }
                setUnderlyingNetworks(network?.let { arrayOf(it) } ?: emptyArray())
            },
            onSettledChange = {
                updates.pending.trySend(Unit)
            },
            onEvent = { appLog.info(AppLog.SOURCE_VPN, it) },
        ).also { it.start() }
    }

    /** Bind native sockets to the selected physical network before protecting them from the VPN. */
    private fun bindAndProtect(fd: Int, requireUnderlyingNetwork: Boolean = false): Boolean {
        val network = routeUpdates?.selection?.value?.network
        if (requireUnderlyingNetwork && network == null) return false
        if (network != null) {
            val duplicate = try {
                ParcelFileDescriptor.fromFd(fd)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot duplicate native socket for network binding", e)
                return false
            }
            try {
                network.bindSocket(duplicate.fileDescriptor)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot bind native socket to the selected network", e)
                return false
            } finally {
                runCatching { duplicate.close() }
                    .onFailure { Log.w(TAG, "Native socket duplicate cleanup failed", it) }
            }
        }
        return protect(fd)
    }

    private fun startReconnectWatchdog() {
        if (reconnectWatchdogJob != null) return
        reconnectWatchdogJob = scope.launch {
            client.state.collect { state ->
                when (state) {
                    is ConnectionState.Reconnecting -> {
                        if (reconnectTimeoutJob == null) {
                            reconnectTimeoutJob = scope.launch {
                                delay(RECONNECT_WARNING_MS.milliseconds)
                                if (client.state.value is ConnectionState.Reconnecting) {
                                    Log.w(TAG, "Still reconnecting; keeping service alive to retry")
                                    appLog.warn(AppLog.SOURCE_VPN, "Still reconnecting after 3 minutes")
                                    notifications.postReconnectTimeoutWarning()
                                }
                            }
                        }
                    }

                    is ConnectionState.Connected -> {
                        reconnectTimeoutJob?.cancel()
                        reconnectTimeoutJob = null
                        notifications.cancelReconnectWarning()
                    }

                    is ConnectionState.Error -> {
                        if (!stopWasRequested) {
                            Log.w(TAG, "Tunnel failed irrecoverably: ${state.message}")
                            stopOnItsOwn(SelfStop.Failure(state.message))
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startNotificationLoop() {
        notificationJob?.cancel()
        val ticker = screenOnFlow()
            .distinctUntilChanged()
            .flatMapLatest { interactive ->
                if (interactive) {
                    flow {
                        while (true) {
                            emit(Unit)
                            delay(NOTIFICATION_REFRESH_MS)
                        }
                    }
                } else {
                    flowOf(Unit)
                }
            }
        notificationJob = scope.launch(Dispatchers.Default) {
            var prevTx = 0L
            var prevRx = 0L
            var prevAtMillis = SystemClock.elapsedRealtime()
            combine(client.state, runtimeStateRepository.state, ticker) { state, runtime, _ ->
                state.effectiveWith(runtime)
            }.collect { state ->
                val s = client.stats() ?: HysteriaClient.TrafficStats(0, 0)
                updateAlwaysOnVpnState()
                val now = SystemClock.elapsedRealtime()
                val elapsedMs = (now - prevAtMillis).coerceAtLeast(1L)
                val txRate = ((s.txBytes - prevTx) * 1000 / elapsedMs).coerceAtLeast(0)
                val rxRate = ((s.rxBytes - prevRx) * 1000 / elapsedMs).coerceAtLeast(0)
                prevTx = s.txBytes
                prevRx = s.rxBytes
                prevAtMillis = now
                notifications.post(state, s, txRate, rxRate)
            }
        }
    }

    private fun startLivenessKick() {
        if (livenessKickJob != null) return
        livenessKickJob = scope.launch {
            merge(
                screenOnFlow().distinctUntilChanged().filter { it }.map { },
                deviceIdleExitFlow(),
            ).collect { checkTunnelLiveness("wake") }
        }
    }

    // Only the first Connected of a tunnel: an auto-reconnect can fire at any
    // hour from a pocket, and buzzing for one is noise rather than feedback.
    private fun startConnectHaptic() {
        if (connectHapticJob != null) return
        connectHapticJob = scope.launch {
            client.state.first { it is ConnectionState.Connected }
            vibrateConnected()
        }
    }

    private suspend fun checkTunnelLiveness(source: String) {
        suspendRunCatching { client.checkConnection() }
            .onFailure { Log.w(TAG, "Liveness check after $source failed", it) }
    }

    private fun deviceSleepMillis(): Long =
        SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()

    private fun startRuntimeHeartbeat() {
        if (runtimeHeartbeatJob != null) return
        runtimeHeartbeatJob = scope.launch {
            var lastSleepMillis = deviceSleepMillis()
            while (isActive) {
                suspendRunCatching {
                    runtimeStateRepository.heartbeat(serviceEpoch, client.state.value)
                }.onFailure {
                    Log.w(TAG, "Failed to persist VPN runtime heartbeat", it)
                }
                delay(RUNTIME_HEARTBEAT_MS)
                val sleepMillis = deviceSleepMillis()
                val slept = sleepMillis - lastSleepMillis
                lastSleepMillis = sleepMillis
                if (slept >= SLEEP_GAP_CHECK_MS) {
                    Log.i(TAG, "Device slept ${slept}ms; re-checking the tunnel")
                    checkTunnelLiveness("sleep")
                }
            }
        }
    }

    private fun deviceIdleExitFlow(): Flow<Unit> = callbackFlow {
        val power = getSystemService(PowerManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (power?.isDeviceIdleMode == false) trySend(Unit)
            }
        }
        registerReceiver(
            receiver,
            IntentFilter(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED),
        )
        awaitClose { unregisterReceiver(receiver) }
    }

    private fun screenOnFlow(): Flow<Boolean> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(intent?.action == Intent.ACTION_SCREEN_ON)
            }
        }
        registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
        )
        trySend(getSystemService(PowerManager::class.java)?.isInteractive ?: true)
        awaitClose { unregisterReceiver(receiver) }
    }

    companion object {
        private const val TAG = "BedlamVpn"
        private const val NOTIFICATION_REFRESH_MS = 1000L
        private const val RECONNECT_WARNING_MS = 3 * 60 * 1000L
        private const val RUNTIME_HEARTBEAT_MS = 30_000L
        private const val SETTINGS_REAPPLY_DEBOUNCE_MS = 500L
        private const val ALWAYS_ON_STATE_REFRESH_MS = 60_000L
        private const val DESTROY_PERSIST_TIMEOUT_MS = 250L
        private const val SLEEP_GAP_CHECK_MS = 20_000L
        private const val TUN_REAPPLY_ATTEMPTS = 2
        private const val TUN_REAPPLY_RETRY_DELAY_MS = 500L
        private const val INITIAL_NETWORK_SELECTION_TIMEOUT_MS = 10_000L
        const val ACTION_STOP = "ru.shapovalov.bedlam.STOP_VPN"
        const val ACTION_RECONNECT = "ru.shapovalov.bedlam.RECONNECT_VPN"
        const val EXTRA_PROFILE_ID = "profile_id"
        const val EXTRA_PROFILE_NAME = "profile_name"
        const val EXTRA_STOP_REQUEST_ID = "stop_request_id"
        const val EXTRA_USER_INITIATED = "user_initiated"
        internal const val REVOKED_LOG_LINE =
            "Android turned off Bedlam's VPN: another VPN app started, " +
                "or the VPN was turned off in system settings"
    }

    private suspend fun updateConnectionName(name: String) {
        withContext(Dispatchers.Main.immediate) {
            connectionName = sanitizeEndpointLabels(name)
            notifications.connectionName = connectionName
        }
    }

    private fun scheduleAlwaysOnVpnStateUpdate() {
        scope.launch { updateAlwaysOnVpnState(force = true) }
    }

    private suspend fun updateAlwaysOnVpnState(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (
            !force &&
            lastAlwaysOnVpnState != null &&
            now - lastAlwaysOnVpnStateWriteMillis < ALWAYS_ON_STATE_REFRESH_MS
        ) {
            return
        }
        val state = withContext(Dispatchers.Main.immediate) {
            when {
                !isAlwaysOn -> AlwaysOnVpnState.Disabled
                isLockdownEnabled -> AlwaysOnVpnState.EnabledWithLockdown
                else -> AlwaysOnVpnState.Enabled
            }
        }
        vpnSessionCoordinator.recordLockdown(state == AlwaysOnVpnState.EnabledWithLockdown)
        if (
            state == lastAlwaysOnVpnState &&
            now - lastAlwaysOnVpnStateWriteMillis < ALWAYS_ON_STATE_REFRESH_MS
        ) {
            return
        }

        suspendRunCatching { powerReliabilityRepository.writeAlwaysOnState(state) }
            .onSuccess {
                lastAlwaysOnVpnState = state
                lastAlwaysOnVpnStateWriteMillis = now
            }
            .onFailure { Log.w(TAG, "Failed to persist Always-on VPN state", it) }
    }

    private class RouteUpdates {
        val pending = Channel<Unit>(Channel.CONFLATED)
        val selection = MutableStateFlow(NetworkSelection())
        var tunDetached: Boolean = false
    }

    private data class NetworkSelection(val network: Network? = null, val revision: Long = 0L)

    private class UnderlyingNetworkChanged : CancellationException("Underlying network changed during TUN setup")

    private data class EstablishedTun(val descriptor: ParcelFileDescriptor, val policy: AppliedAppPolicy)

    private fun persistUnexpectedDestroyIfNeeded() {
        if (stopWasRequested || !client.state.value.isActiveTunnel) return
        runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(DESTROY_PERSIST_TIMEOUT_MS) {
                    runtimeStateRepository.markInterrupted(serviceEpoch, "Service destroyed")
                } ?: Log.w(TAG, "Timed out persisting unexpected service destroy")
            }
        }.onFailure {
            Log.w(TAG, "Failed to persist unexpected service destroy", it)
        }
    }
}

internal suspend fun ProfileRepository.profileForStart(requestedId: String?): Profile? =
    getActive()?.takeIf { requestedId == null || requestedId == it.id }
