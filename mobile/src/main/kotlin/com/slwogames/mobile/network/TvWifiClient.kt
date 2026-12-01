package com.slwogames.mobile.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.slwogames.protocol.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

enum class TvConnState(val labelAr: String) {
    DISCONNECTED("غير متصل بالتلفزيون"),
    CONNECTING("جاري الاتصال..."),
    CONNECTED("متصل بالتلفزيون ✓")
}

class TvWifiClient(private val scope: CoroutineScope) {
    private val http = HttpClient(OkHttp) { install(WebSockets) { pingInterval = ProtocolConstants.HEARTBEAT_INTERVAL_MS } }
    private val _state = MutableStateFlow(TvConnState.DISCONNECTED)
    val state: StateFlow<TvConnState> = _state.asStateFlow()
    private val _tvName = MutableStateFlow<String?>(null)
    val tvName: StateFlow<String?> = _tvName.asStateFlow()

    private var job: Job? = null
    private var session: WebSocketSession? = null

    fun connect(payload: PairingPayload) {
        disconnect()
        job = scope.launch(Dispatchers.IO) {
            var backoff = 1500L
            while (isActive) {
                _state.value = TvConnState.CONNECTING
                try {
                    val ws = http.webSocketSession("ws://${payload.host}:${payload.port}${ProtocolConstants.WS_PATH}")
                    session = ws
                    val dev = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                    ws.send(Frame.Text(ProtocolJson.codec.encodeToString(SlwoMessage.serializer(), SlwoMessage.AuthRequest(payload.token, dev))))
                    for (f in ws.incoming) {
                        if (f !is Frame.Text) continue
                        val msg = runCatching { ProtocolJson.codec.decodeFromString(SlwoMessage.serializer(), f.readText()) }.getOrNull()
                        if (msg is SlwoMessage.AuthResult && msg.accepted) {
                            _state.value = TvConnState.CONNECTED
                            _tvName.value = msg.tvName
                            backoff = 1500L
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    session = null
                    _state.value = TvConnState.DISCONNECTED
                }
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(8000L)
            }
        }
    }

    fun disconnect() {
        job?.cancel(); job = null
        scope.launch(Dispatchers.IO) { runCatching { session?.close() }; session = null; _state.value = TvConnState.DISCONNECTED }
    }

    suspend fun sendSubtitle(en: String, ar: String, slot: SubtitleSlot, game: String) {
        val s = session ?: return
        val msg = SlwoMessage.SubtitleUpdate(UUID.randomUUID().toString(), en, ar, slot, game)
        runCatching { s.send(Frame.Text(ProtocolJson.codec.encodeToString(SlwoMessage.serializer(), msg))) }
    }

    suspend fun sendToggle(visible: Boolean) {
        val s = session ?: return
        runCatching { s.send(Frame.Text(ProtocolJson.codec.encodeToString(SlwoMessage.serializer(), SlwoMessage.ToggleVisibility(visible)))) }
    }
}

class TvNsdDiscovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var listener: NsdManager.DiscoveryListener? = null
    private val _tvs = MutableStateFlow<List<PairingPayload>>(emptyList())
    val tvs: StateFlow<List<PairingPayload>> = _tvs.asStateFlow()

    fun start() {
        stop()
        _tvs.value = emptyList()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(p0: String) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType != ProtocolConstants.NSD_SERVICE_TYPE) return
                runCatching {
                    nsd?.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(p0: NsdServiceInfo, p1: Int) = Unit
                        override fun onServiceResolved(r: NsdServiceInfo) {
                            val host = r.host?.hostAddress ?: return
                            val token = r.attributes["token"]?.decodeToString().orEmpty()
                            val name = r.attributes["tvName"]?.decodeToString() ?: "Slwo games TV"
                            _tvs.update { list -> list.filterNot { it.host == host } + PairingPayload(name, host, r.port, token) }
                        }
                    })
                }
            }
            override fun onServiceLost(p0: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(p0: String) = Unit
            override fun onStartDiscoveryFailed(p0: String, p1: Int) = stop()
            override fun onStopDiscoveryFailed(p0: String, p1: Int) = Unit
        }
        listener = l
        runCatching { nsd?.discoverServices(ProtocolConstants.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    fun stop() {
        listener?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        listener = null
    }
}
