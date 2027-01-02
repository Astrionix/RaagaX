package com.music.raaga.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure predicate deciding whether a network has validated internet access.
 *
 * Connected Wi-Fi / captive-portal / dead-WAN networks report
 * [NetworkCapabilities.NET_CAPABILITY_INTERNET] without
 * [NetworkCapabilities.NET_CAPABILITY_VALIDATED] and are treated as offline.
 */
internal fun hasValidatedInternet(
    hasActiveNetwork: Boolean,
    hasInternetCapability: Boolean,
    isValidated: Boolean,
    isSuspended: Boolean = false,
): Boolean = hasActiveNetwork && hasInternetCapability && isValidated && !isSuspended

/**
 * Process-wide reactive internet availability tracker.
 *
 * Uses [ConnectivityManager.registerDefaultNetworkCallback] and publishes both
 * [isOnline] and [isOffline] synchronously on updates so UI, playback, cache,
 * and download recovery stay consistent without polling or app restarts.
 */
object NetworkMonitor {

    private val installed = AtomicBoolean(false)
    private val lastSyncNanos = AtomicLong(0L)
    private var connectivityManager: ConnectivityManager? = null

    private const val SYNC_THROTTLE_NANOS = 250_000_000L

    @Volatile
    private var testOfflineOverride: Boolean? = null

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    /** Increments when Android switches to a newly available default network (Wi-Fi <-> cellular). */
    private val _networkEpoch = MutableStateFlow(0L)
    val networkEpoch: StateFlow<Long> = _networkEpoch.asStateFlow()

    @Volatile
    private var lastNetworkHandle: Long? = null

    fun init(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return
        connectivityManager = manager
        refresh(manager)
        if (!installed.compareAndSet(false, true)) return

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refresh(manager, network)
                val handle = runCatching { network.networkHandle }.getOrNull()
                if (handle != lastNetworkHandle) {
                    lastNetworkHandle = handle
                    _networkEpoch.value += 1L
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) = publishFromCapabilities(manager.activeNetwork, network, networkCapabilities, manager)

            override fun onLost(network: Network) {
                val active = runCatching { manager.activeNetwork }.getOrNull()
                if (active == null || active == network) {
                    publish(online = false)
                } else {
                    refresh(manager)
                }
            }

            override fun onUnavailable() = publish(online = false)
        }

        val callbackOk = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        if (!callbackOk) {
            installed.set(false)
        } else {
            refresh(manager)
        }

        // Complement ConnectivityManager callback with airplane-mode broadcasts
        // so OEM background-freeze / teardown lags flip offline immediately.
        runCatching {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    refresh(manager)
                }
            }
            ContextCompat.registerReceiver(
                app,
                receiver,
                IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    /** Current offline state synchronously; respects [setOfflineForTest] when active. */
    fun isCurrentlyOffline(): Boolean {
        testOfflineOverride?.let { return it }
        refreshIfStale()
        return _isOffline.value
    }

    /** Current online state synchronously; respects [setOfflineForTest] when active. */
    fun isCurrentlyOnline(): Boolean = !isCurrentlyOffline()

    /** Re-evaluates the default network synchronously if initialized. */
    fun refreshNow() {
        val manager = connectivityManager ?: return
        refresh(manager)
    }

    private fun refreshIfStale() {
        val manager = connectivityManager ?: return
        val now = System.nanoTime()
        val last = lastSyncNanos.get()
        if (now - last >= SYNC_THROTTLE_NANOS && lastSyncNanos.compareAndSet(last, now)) {
            refresh(manager)
        }
    }

    private fun refresh(manager: ConnectivityManager, hintedNetwork: Network? = null) {
        lastSyncNanos.set(System.nanoTime())
        val active = runCatching { manager.activeNetwork }.getOrNull() ?: hintedNetwork
        val caps = active?.let { runCatching { manager.getNetworkCapabilities(it) }.getOrNull() }
        val online = evaluateCapabilities(active != null, caps)
        publish(online)
    }

    private fun publishFromCapabilities(
        activeNetwork: Network?,
        changedNetwork: Network,
        capabilities: NetworkCapabilities,
        manager: ConnectivityManager,
    ) {
        lastSyncNanos.set(System.nanoTime())
        if (activeNetwork == null) {
            publish(online = false)
            return
        }
        if (activeNetwork != changedNetwork) {
            refresh(manager, activeNetwork)
            return
        }
        publish(evaluateCapabilities(hasActiveNetwork = true, caps = capabilities))
    }

    private fun evaluateCapabilities(hasActiveNetwork: Boolean, caps: NetworkCapabilities?): Boolean {
        if (!hasActiveNetwork || caps == null) return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            false
        }
        return hasValidatedInternet(
            hasActiveNetwork = true,
            hasInternetCapability = hasInternet,
            isValidated = isValidated,
            isSuspended = isSuspended,
        )
    }

    private fun publish(online: Boolean) {
        val effectiveOnline = testOfflineOverride?.let { !it } ?: online
        _isOnline.value = effectiveOnline
        _isOffline.value = !effectiveOnline
    }

    /** Test hook to simulate connectivity drops/reconnects deterministically. */
    internal fun setOfflineForTest(offline: Boolean?) {
        testOfflineOverride = offline
        if (offline != null) {
            _isOnline.value = !offline
            _isOffline.value = offline
        } else {
            connectivityManager?.let(::refresh) ?: run {
                _isOnline.value = true
                _isOffline.value = false
            }
        }
    }
}
