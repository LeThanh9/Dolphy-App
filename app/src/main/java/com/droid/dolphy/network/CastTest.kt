package com.droid.dolphy.network

import android.content.Context
import com.droid.dolphy.tvcast.VideoServer
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume

data class CastOutcome(val ok: Boolean, val message: String)








object CastTest {
    private val executor: Executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "dolphy-cast-test").apply { isDaemon = true }
    }

    @Volatile
    private var server: VideoServer? = null

    @Volatile
    private var serverAsset: String? = null

    @Volatile
    private var cachedFile: File? = null

    fun initialize(context: Context, onReady: (CastContext?) -> Unit) {
        runCatching {
            CastContext.getSharedInstance(context.applicationContext, executor)
                .addOnSuccessListener { onReady(it) }
                .addOnFailureListener { onReady(null) }
        }.onFailure { onReady(null) }
    }


    fun prepare(context: Context, assetName: String = "smart_check/cast_card.mp4"): String? {
        val file = ensureFile(context, assetName) ?: return null
        val ip = localAddress() ?: return null
        var current = server
        if (current == null || serverAsset != assetName) {
            runCatching { current?.stop() }
            current = runCatching {
                VideoServer(file, "video/mp4").apply { start() }
            }.getOrNull()
            server = current
            serverAsset = assetName
        }
        current ?: return null
        return "http://$ip:${current.listeningPort}/video"
    }


    suspend fun castHack(context: Context, assetName: String): CastOutcome {
        val url = prepare(context, assetName) ?: return CastOutcome(false, "нет локального IP")
        return loadToCurrentSession(context, url, "Hacked by dolphy", "Dolphy LAN Collapse")
    }

    suspend fun cast(context: Context): CastOutcome {
        val url = prepare(context) ?: return CastOutcome(false, "нет локального IP")
        return loadToCurrentSession(context, url, "LAN Collapse", "Dolphy")
    }

    private suspend fun loadToCurrentSession(
        context: Context,
        url: String,
        title: String,
        subtitle: String,
    ): CastOutcome {
        val castContext = awaitCastContext(context)
            ?: return CastOutcome(false, "Cast недоступен")
        val client = withContext(Dispatchers.Main) {
            castContext.sessionManager.currentCastSession?.remoteMediaClient
        } ?: return CastOutcome(false, "сначала выберите ТВ через кнопку Cast")

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, title)
            putString(MediaMetadata.KEY_SUBTITLE, subtitle)
        }
        val media = MediaInfo.Builder(url)
            .setContentType("video/mp4")
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .build()
        val loaded = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                runCatching {
                    client.load(
                        MediaLoadRequestData.Builder()
                            .setMediaInfo(media)
                            .setAutoplay(true)
                            .build()
                    ).setResultCallback { result ->
                        if (continuation.isActive) continuation.resume(result.status.isSuccess)
                    }
                }.onFailure {
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        }
        return if (loaded) CastOutcome(true, "видео отправлено на ТВ")
        else CastOutcome(false, "Cast не принял видео")
    }

    fun stop() {
        runCatching { server?.stop() }
        server = null
        serverAsset = null
    }

    private suspend fun awaitCastContext(context: Context): CastContext? =
        suspendCancellableCoroutine { continuation ->
            runCatching {
                CastContext.getSharedInstance(context.applicationContext, executor)
                    .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                    .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
            }.onFailure {
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private fun ensureFile(context: Context, assetName: String = "smart_check/cast_card.mp4"): File? {
        val cacheName = "cast_" + assetName.replace('/', '_')
        val file = File(context.cacheDir, cacheName)
        if (!file.exists() || file.length() < 1_024) {
            runCatching {
                context.assets.open(assetName).use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
            }.getOrElse { return null }
        }
        cachedFile = file
        return file
    }

    private fun localAddress(): String? =
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.sortedBy {
                if (it.name.startsWith("wlan") || it.name.startsWith("eth") || it.name.startsWith("ap")) 0 else 1
            }
            ?.flatMap { it.inetAddresses.toList() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress || it.isLinkLocalAddress }
            ?.hostAddress
}
