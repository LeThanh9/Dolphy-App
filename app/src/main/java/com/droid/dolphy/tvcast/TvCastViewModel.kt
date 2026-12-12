package com.droid.dolphy.tvcast

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.droid.dolphy.R
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume

data class CastTargetDevice(
    val id: String,
    val name: String,
    val ip: String? = null,
    val modelName: String? = null,
    val protocols: List<String> = emptyList(),
    val dlnaRenderer: DlnaRenderer? = null,
    val castRouteId: String? = null,
    val castDeviceId: String? = null,
    val isConnected: Boolean = false,
) {
    val canDirectCast: Boolean
        get() = dlnaRenderer != null || castRouteId != null
}

data class TvCastState(
    val selectedUri: Uri? = null,
    val videoTitle: String? = null,
    val videoUrl: String? = null,
    val mime: String = "video/mp4",
    val importing: Boolean = false,
    val scanning: Boolean = false,
    val devices: List<CastTargetDevice> = emptyList(),
    val notice: String? = null,
    val noticeIsError: Boolean = false,
    val castingDeviceId: String? = null,
    val activeDeviceId: String? = null,
)

private val castExecutor: Executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "dolphy-cast").apply { isDaemon = true }
}

class TvCastViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val transport = DlnaTransport(application)
    private val _state = MutableStateFlow(TvCastState())
    val state = _state.asStateFlow()

    private var server: VideoServer? = null
    private var cachedVideo: File? = null
    private var importJob: Job? = null
    private var discoveryJob: Job? = null
    private var castJob: Job? = null

    private var castContext: CastContext? = null
    private var castSelector: MediaRouteSelector? = null
    private var mediaRouter: MediaRouter? = null

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            syncCastRoutes()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            syncCastRoutes()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            syncCastRoutes()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            syncCastRoutes()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            syncCastRoutes()
        }
    }

    init {
        initCastDiscovery()
    }

    private fun initCastDiscovery() {
        runCatching {
            CastContext.getSharedInstance(app.applicationContext, castExecutor)
                .addOnSuccessListener { ctx ->
                    viewModelScope.launch(Dispatchers.Main) {
                        castContext = ctx
                        val selector = runCatching { ctx.mergedSelector }.getOrNull() ?: return@launch
                        castSelector = selector
                        val router = MediaRouter.getInstance(app.applicationContext)
                        mediaRouter = router
                        runCatching {
                            router.addCallback(
                                selector,
                                routerCallback,
                                MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or
                                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                            )
                        }
                        syncCastRoutes()
                    }
                }
        }
    }

    private fun syncCastRoutes() {
        val router = mediaRouter ?: return
        val selector = castSelector ?: return
        val activeSessionDeviceId = runCatching {
            castContext?.sessionManager?.currentCastSession?.castDevice?.deviceId
        }.getOrNull()

        val routes = router.routes.filter { route ->
            !route.isDefault && route.isEnabled && route.matchesSelector(selector)
        }

        for (route in routes) {
            val castDevice = runCatching { CastDevice.getFromBundle(route.extras) }.getOrNull()
            if (castDevice != null &&
                !castDevice.hasCapability(CastDevice.CAPABILITY_VIDEO_OUT) &&
                castDevice.hasCapability(CastDevice.CAPABILITY_AUDIO_OUT)
            ) {

                continue
            }
            val ip = castDevice?.inetAddress?.hostAddress
            val name = castDevice?.friendlyName?.takeIf { it.isNotBlank() } ?: route.name
            val model = castDevice?.modelName?.takeIf { it.isNotBlank() }
                ?: route.description?.takeIf { it.isNotBlank() }
            val devId = castDevice?.deviceId
            val connected = (devId != null && devId == activeSessionDeviceId) || route.isSelected

            publishDevice(
                CastTargetDevice(
                    id = ip ?: "cast:${route.id}",
                    name = name,
                    ip = ip,
                    modelName = model,
                    protocols = listOf("Google Cast"),
                    castRouteId = route.id,
                    castDeviceId = devId,
                    isConnected = connected,
                )
            )
        }
    }

    fun importVideo(uri: Uri) {
        importJob?.cancel()
        val displayName = resolveDisplayName(uri) ?: "Dolphy Video"
        val resolvedMime = resolveMime(uri, displayName)
        val ext = extensionForMime(resolvedMime, displayName)

        _state.update {
            it.copy(
                selectedUri = uri,
                videoTitle = displayName,
                importing = true,
                notice = app.getString(R.string.cast_importing),
                noticeIsError = false,
            )
        }

        importJob = viewModelScope.launch {
            var candidate: File? = null
            var newServer: VideoServer? = null
            try {
                val ip = localAddress() ?: error(app.getString(R.string.cast_network_missing))
                withContext(Dispatchers.IO) {
                    val file = File.createTempFile("dolphy_cast_", ext, app.cacheDir)
                    candidate = file
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                check(app.cacheDir.usableSpace > count + 1024 * 1024) {
                                    app.getString(R.string.cast_file_too_large)
                                }
                                output.write(buffer, 0, count)
                            }
                        }
                    } ?: error(app.getString(R.string.cast_import_failed))
                    check(file.length() > 0) { app.getString(R.string.cast_import_failed) }
                    newServer = VideoServer(file, resolvedMime).apply { start(30_000, false) }
                }
                ensureActive()
                server?.stop()
                cachedVideo?.delete()
                cachedVideo = candidate
                server = newServer
                val port = newServer!!.listeningPort
                candidate = null
                newServer = null
                _state.update {
                    it.copy(
                        videoUrl = "http://$ip:$port/video$ext",
                        mime = resolvedMime,
                        importing = false,
                        notice = app.getString(R.string.cast_ready),
                        noticeIsError = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        importing = false,
                        notice = app.getString(R.string.cast_failed, error.message ?: error.javaClass.simpleName),
                        noticeIsError = true,
                    )
                }
            } finally {
                newServer?.stop()
                candidate?.delete()
            }
        }
    }

    fun discover() {
        if (discoveryJob?.isActive == true) return
        _state.update { it.copy(scanning = true) }

        discoveryJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.Main) {
                    val router = mediaRouter
                    val selector = castSelector
                    if (router != null && selector != null) {
                        runCatching {
                            router.removeCallback(routerCallback)
                            router.addCallback(
                                selector,
                                routerCallback,
                                MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or
                                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
                            )
                        }
                    }
                    syncCastRoutes()
                }

                withContext(Dispatchers.IO) {
                    coroutineScope {
                        launch { scanDlna() }
                        launch { scanNsd() }
                        launch { scanLanTvPorts() }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        notice = app.getString(R.string.cast_discovery_failed, error.message.orEmpty()),
                        noticeIsError = true,
                    )
                }
            } finally {
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _state.update { it.copy(scanning = false) }
    }

    private suspend fun scanDlna() {
        runCatching {
            transport.discover { renderer ->
                val ip = renderer.host.takeIf { it.isNotBlank() }
                publishDevice(
                    CastTargetDevice(
                        id = ip ?: "dlna:${renderer.controlUrl}",
                        name = renderer.name,
                        ip = ip,
                        modelName = renderer.modelName,
                        protocols = listOf("DLNA"),
                        dlnaRenderer = renderer,
                    )
                )
            }
        }
    }

    private suspend fun scanNsd() {
        val nsd = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val types = listOf(
            "_googlecast._tcp." to "Google Cast",
            "_airplay._tcp." to "AirPlay",
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        val queue = ArrayDeque<Pair<NsdServiceInfo, String>>()
        val seen = mutableSetOf<String>()
        var resolving = false

        fun drain() {
            val next = synchronized(queue) {
                if (resolving) return
                queue.removeFirstOrNull()?.also { resolving = true }
            } ?: return
            val info = next.first
            val protocol = next.second
            runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        synchronized(queue) { resolving = false }
                        drain()
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val address = serviceInfo.host
                        val ip = address?.hostAddress
                        if (address is Inet4Address && ip != null && (address.isSiteLocalAddress || address.isLinkLocalAddress)) {
                            val cleanName = serviceInfo.serviceName
                                .replace(Regex("-[0-9a-fA-F]{16,}$"), "")
                                .ifBlank { ip }
                            publishDevice(
                                CastTargetDevice(
                                    id = ip,
                                    name = cleanName,
                                    ip = ip,
                                    protocols = listOf(protocol),
                                )
                            )
                        }
                        synchronized(queue) { resolving = false }
                        drain()
                    }
                })
            }.onFailure {
                synchronized(queue) { resolving = false }
                drain()
            }
        }

        try {
            types.forEach { (type, protocol) ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onServiceFound(info: NsdServiceInfo) {
                        val key = "$type/${info.serviceName}"
                        val added = synchronized(seen) { seen.add(key) }
                        if (added) {
                            synchronized(queue) { queue.addLast(info to protocol) }
                            drain()
                        }
                    }

                    override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                }
                runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
                    .onSuccess { listeners += listener }
            }
            delay(3_200)
            val deadline = System.currentTimeMillis() + 1_200
            while (System.currentTimeMillis() < deadline &&
                synchronized(queue) { queue.isNotEmpty() || resolving }
            ) {
                delay(80)
            }
        } finally {
            listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
        }
    }

    private suspend fun scanLanTvPorts() {
        val self = localAddress() ?: return
        val prefix = self.substringBeforeLast('.', missingDelimiterValue = "")
        if (prefix.isBlank()) return

        val tvPorts = listOf(
            8008, 8009, 7676, 9197, 49152, 38400, 8200, 52235,
            8001, 8002, 3000, 3001, 8060, 6091,
        )
        val gate = Semaphore(48)

        coroutineScope {
            (1..254).map { last ->
                async {
                    val ip = "$prefix.$last"
                    if (ip == self) return@async


                    val openPorts = mutableSetOf<Int>()
                    for (port in tvPorts) {
                        currentCoroutineContext().ensureActive()
                        val open = gate.withPermit { probeTcp(ip, port, 160) }
                        if (open) openPorts += port
                    }
                    if (openPorts.isEmpty()) return@async

                    val dlnaRenderer = transport.probeHostForDlna(ip, openPorts)
                    val protocols = mutableListOf<String>()
                    var friendlyName: String? = dlnaRenderer?.name
                    var modelName: String? = dlnaRenderer?.modelName

                    if (dlnaRenderer != null) {
                        protocols += "DLNA"
                    }
                    if (8008 in openPorts || 8009 in openPorts) {
                        protocols += "Google Cast"
                        if (friendlyName == null || friendlyName == ip) {
                            val eureka = fetchEurekaInfo(ip)
                            if (eureka != null) {
                                friendlyName = eureka.first
                                modelName = modelName ?: eureka.second
                            }
                        }
                    }
                    if (8001 in openPorts || 8002 in openPorts) {
                        protocols += "Samsung TV"
                        if (friendlyName == null || friendlyName == ip) {
                            friendlyName = fetchSamsungName(ip) ?: friendlyName
                        }
                    }
                    if (3000 in openPorts || 3001 in openPorts) {
                        protocols += "LG webOS"
                    }
                    if (8060 in openPorts) {
                        protocols += "Roku"
                        if (friendlyName == null || friendlyName == ip) {
                            friendlyName = fetchRokuName(ip) ?: friendlyName
                        }
                    }
                    if (6091 in openPorts) {
                        protocols += "Mi TV"
                    }

                    if (protocols.isNotEmpty()) {
                        publishDevice(
                            CastTargetDevice(
                                id = ip,
                                name = friendlyName?.takeIf { it.isNotBlank() } ?: "Smart TV ($ip)",
                                ip = ip,
                                modelName = modelName,
                                protocols = protocols.distinct(),
                                dlnaRenderer = dlnaRenderer,
                            )
                        )
                    }
                }
            }.awaitAll()
        }
    }

    private fun publishDevice(incoming: CastTargetDevice) {
        _state.update { current ->
            val index = current.devices.indexOfFirst { existing ->
                existing.id == incoming.id ||
                    (incoming.ip != null && existing.ip == incoming.ip) ||
                    (incoming.castRouteId != null && existing.castRouteId == incoming.castRouteId) ||
                    (incoming.castDeviceId != null && existing.castDeviceId == incoming.castDeviceId)
            }
            if (index < 0) {
                val sorted = (current.devices + incoming).sortedWith(
                    compareByDescending<CastTargetDevice> { it.canDirectCast }
                        .thenBy { it.name.lowercase() }
                )
                current.copy(devices = sorted)
            } else {
                val existing = current.devices[index]
                val preferredName = when {
                    existing.name.startsWith("Smart TV (") && !incoming.name.startsWith("Smart TV (") -> incoming.name
                    existing.name == existing.ip && incoming.name != incoming.ip -> incoming.name
                    incoming.dlnaRenderer != null && existing.dlnaRenderer == null && incoming.name != incoming.ip -> incoming.name
                    else -> existing.name
                }
                val merged = existing.copy(
                    id = incoming.ip ?: existing.ip ?: existing.id,
                    name = preferredName,
                    ip = existing.ip ?: incoming.ip,
                    modelName = existing.modelName ?: incoming.modelName,
                    protocols = (existing.protocols + incoming.protocols).distinct(),
                    dlnaRenderer = existing.dlnaRenderer ?: incoming.dlnaRenderer,
                    castRouteId = existing.castRouteId ?: incoming.castRouteId,
                    castDeviceId = existing.castDeviceId ?: incoming.castDeviceId,
                    isConnected = existing.isConnected || incoming.isConnected,
                )
                val updatedList = current.devices.toMutableList().apply { set(index, merged) }
                    .sortedWith(
                        compareByDescending<CastTargetDevice> { it.canDirectCast }
                            .thenBy { it.name.lowercase() }
                    )
                current.copy(devices = updatedList)
            }
        }
    }

    fun castTo(device: CastTargetDevice) {
        val currentState = _state.value
        val videoUrl = currentState.videoUrl
        if (videoUrl == null) {
            _state.update {
                it.copy(
                    notice = app.getString(R.string.cast_pick_video_first),
                    noticeIsError = true,
                )
            }
            return
        }
        if (currentState.castingDeviceId != null) return

        castJob?.cancel()
        _state.update {
            it.copy(
                castingDeviceId = device.id,
                notice = app.getString(R.string.cast_loading_device, device.name),
                noticeIsError = false,
            )
        }

        castJob = viewModelScope.launch {
            try {
                val title = currentState.videoTitle ?: "Dolphy Video"
                val mime = currentState.mime
                var castSucceeded = false
                var castFailure: Throwable? = null


                val routeId = device.castRouteId ?: findMatchingCastRouteId(device)
                if (routeId != null && castContext != null) {
                    val castOutcome = runCatching {
                        castViaGoogleCast(routeId, videoUrl, mime, title)
                    }
                    if (castOutcome.isSuccess) {
                        castSucceeded = true
                    } else {
                        castFailure = castOutcome.exceptionOrNull()
                    }
                }


                if (!castSucceeded && device.dlnaRenderer != null) {
                    withContext(Dispatchers.IO) {
                        transport.play(device.dlnaRenderer, videoUrl, mime, title)
                    }
                    castSucceeded = true
                }

                if (castSucceeded) {
                    _state.update {
                        it.copy(
                            castingDeviceId = null,
                            activeDeviceId = device.id,
                            notice = app.getString(R.string.cast_loaded_device, device.name),
                            noticeIsError = false,
                        )
                    }
                } else {
                    val reason = castFailure?.message ?: app.getString(R.string.cast_unsupported_device)
                    _state.update {
                        it.copy(
                            castingDeviceId = null,
                            notice = app.getString(R.string.cast_failed, reason),
                            noticeIsError = true,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        castingDeviceId = null,
                        notice = app.getString(R.string.cast_failed, error.message ?: error.javaClass.simpleName),
                        noticeIsError = true,
                    )
                }
            }
        }
    }

    private suspend fun findMatchingCastRouteId(device: CastTargetDevice): String? = withContext(Dispatchers.Main) {
        val router = mediaRouter ?: return@withContext null
        val selector = castSelector ?: return@withContext null
        router.routes.firstOrNull { route ->
            if (route.isDefault || !route.isEnabled || !route.matchesSelector(selector)) return@firstOrNull false
            val castDev = runCatching { CastDevice.getFromBundle(route.extras) }.getOrNull()
            (device.ip != null && castDev?.inetAddress?.hostAddress == device.ip) ||
                route.name.equals(device.name, ignoreCase = true)
        }?.id
    }

    private suspend fun castViaGoogleCast(
        routeId: String,
        videoUrl: String,
        mime: String,
        title: String,
    ) {
        val ctx = castContext ?: error("Google Cast unavailable")
        val router = mediaRouter ?: error("MediaRouter unavailable")

        val session = withContext(Dispatchers.Main) {
            val route = router.routes.firstOrNull { it.id == routeId }
                ?: error("Cast device is no longer reachable")
            val targetDevice = runCatching { CastDevice.getFromBundle(route.extras) }.getOrNull()
            val current = ctx.sessionManager.currentCastSession
            if (current != null && current.isConnected &&
                (targetDevice == null || current.castDevice?.deviceId == targetDevice.deviceId)
            ) {
                current
            } else {
                awaitCastSession(ctx, router, route)
            }
        }

        val remoteClient = withContext(Dispatchers.Main) {
            session.remoteMediaClient
        } ?: error("Cast media client unavailable")

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
            putString(MediaMetadata.KEY_SUBTITLE, "Dolphy SmartTV Cast")
        }
        val mediaInfo = MediaInfo.Builder(videoUrl)
            .setContentType(mime)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .build()

        val status = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                remoteClient.load(
                    MediaLoadRequestData.Builder()
                        .setMediaInfo(mediaInfo)
                        .setAutoplay(true)
                        .build()
                ).setResultCallback { result ->
                    if (cont.isActive) cont.resume(result.status)
                }
            }
        }
        if (!status.isSuccess) {
            error(status.statusMessage ?: "Cast error ${status.statusCode}")
        }
    }

    private suspend fun awaitCastSession(
        ctx: CastContext,
        router: MediaRouter,
        route: MediaRouter.RouteInfo,
    ): CastSession = withTimeout(14_000L) {
        suspendCancellableCoroutine { cont ->
            val sessionManager = ctx.sessionManager
            val listener = object : SessionManagerListener<CastSession> {
                override fun onSessionStarting(session: CastSession) = Unit
                override fun onSessionStarted(session: CastSession, sessionId: String) {
                    sessionManager.removeSessionManagerListener(this, CastSession::class.java)
                    if (cont.isActive) cont.resume(session)
                }

                override fun onSessionStartFailed(session: CastSession, error: Int) {
                    sessionManager.removeSessionManagerListener(this, CastSession::class.java)
                    if (cont.isActive) {
                        cont.cancel(IllegalStateException("Cast session failed ($error)"))
                    }
                }

                override fun onSessionEnding(session: CastSession) = Unit
                override fun onSessionEnded(session: CastSession, error: Int) = Unit
                override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
                override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
                    sessionManager.removeSessionManagerListener(this, CastSession::class.java)
                    if (cont.isActive) cont.resume(session)
                }

                override fun onSessionResumeFailed(session: CastSession, error: Int) {
                    sessionManager.removeSessionManagerListener(this, CastSession::class.java)
                    if (cont.isActive) {
                        cont.cancel(IllegalStateException("Cast resume failed ($error)"))
                    }
                }

                override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
            }

            sessionManager.addSessionManagerListener(listener, CastSession::class.java)
            cont.invokeOnCancellation {
                sessionManager.removeSessionManagerListener(listener, CastSession::class.java)
            }
            router.selectRoute(route)
        }
    }

    fun showError(message: String) {
        _state.update { it.copy(notice = message, noticeIsError = true) }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(idx)?.takeIf { it.isNotBlank() }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun resolveMime(uri: Uri, displayName: String): String {
        val raw = runCatching { app.contentResolver.getType(uri) }.getOrNull()
        if (raw != null && raw.startsWith("video/") && !raw.contains('*')) {
            return raw
        }
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val fromExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (fromExt != null && fromExt.startsWith("video/")) {
            return fromExt
        }
        return when (ext) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            else -> "video/mp4"
        }
    }

    private fun extensionForMime(mime: String, displayName: String): String {
        val fromName = displayName.substringAfterLast('.', "").lowercase()
            .takeIf { it in setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "ts", "3gp") }
        if (fromName != null) return ".$fromName"
        return when (mime.lowercase()) {
            "video/x-matroska" -> ".mkv"
            "video/webm" -> ".webm"
            "video/quicktime" -> ".mov"
            "video/x-msvideo" -> ".avi"
            "video/mp2t" -> ".ts"
            "video/3gpp" -> ".3gp"
            else -> ".mp4"
        }
    }

    private fun probeTcp(ip: String, port: Int, timeoutMs: Int): Boolean = runCatching {
        Socket().use {
            it.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    private fun fetchEurekaInfo(ip: String): Pair<String, String?>? = runCatching {
        val body = httpGet("http://$ip:8008/setup/eureka_info?options=detail", 1_000) ?: return@runCatching null
        val json = JSONObject(body)
        val name = json.optString("name").takeIf { it.isNotBlank() } ?: return@runCatching null
        val model = json.optString("model_name").takeIf { it.isNotBlank() }
        name to model
    }.getOrNull()

    private fun fetchSamsungName(ip: String): String? = runCatching {
        val body = httpGet("http://$ip:8001/api/v2/", 1_000) ?: return@runCatching null
        val json = JSONObject(body)
        json.optJSONObject("device")?.optString("name")?.takeIf { it.isNotBlank() }
            ?: json.optString("name").takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun fetchRokuName(ip: String): String? = runCatching {
        val body = httpGet("http://$ip:8060/query/device-info", 1_000) ?: return@runCatching null
        Regex("<friendly-device-name>([^<]+)</friendly-device-name>")
            .find(body)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
            ?: Regex("<model-name>([^<]+)</model-name>")
                .find(body)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun httpGet(urlString: String, timeoutMs: Int): String? {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }.take(32 * 1024)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun localAddress(): String? {

        runCatching {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            val active = cm?.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            ) {
                val lp = cm.getLinkProperties(active)
                val wifiIp = lp?.linkAddresses
                    ?.map { it.address }
                    ?.filterIsInstance<Inet4Address>()
                    ?.firstOrNull { it.isSiteLocalAddress || it.isLinkLocalAddress }
                    ?.hostAddress
                if (wifiIp != null) return wifiIp
            }
        }

        return NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.sortedBy {
                val name = it.name.lowercase()
                when {
                    name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") -> 0
                    name.startsWith("eth") -> 1
                    else -> 2
                }
            }
            ?.flatMap { it.inetAddresses.toList() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress || it.isLinkLocalAddress }
            ?.hostAddress
    }

    override fun onCleared() {
        importJob?.cancel()
        discoveryJob?.cancel()
        castJob?.cancel()
        runCatching { mediaRouter?.removeCallback(routerCallback) }
        server?.stop()
        cachedVideo?.delete()
        super.onCleared()
    }
}
