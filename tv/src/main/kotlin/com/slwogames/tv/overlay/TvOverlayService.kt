package com.slwogames.tv.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.slwogames.protocol.OverlayStyleConfig
import com.slwogames.protocol.PairingPayload
import com.slwogames.protocol.ProtocolConstants
import com.slwogames.protocol.ProtocolJson
import com.slwogames.protocol.SlwoMessage
import com.slwogames.protocol.SubtitleSlot
import com.slwogames.tv.MainActivity
import com.slwogames.tv.SlwoTvApp
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.Duration

data class TvUiState(
    val localIp: String = "0.0.0.0",
    val port: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val token: String = "",
    val pairingPayload: PairingPayload? = null,
    val connectedPhone: String? = null,
    val overlayGranted: Boolean = false,
    val style: OverlayStyleConfig = OverlayStyleConfig(),
    val lastMainAr: String = "",
    val lastSecAr: String = ""
)

class TvOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var overlay: DualSubtitleOverlayController
    private var server: ApplicationEngine? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    override fun onCreate() {
        super.onCreate()
        active = this
        overlay = DualSubtitleOverlayController(this)
        startForeground(4041, buildNotification())
        startAll()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TEST -> {
                overlay.showSubtitle(
                    "تمسّك بموقعك! المهمة تبدأ الآن.",
                    "Hold your ground!",
                    SubtitleSlot.MAIN_DIALOGUE,
                    5000L
                )
                overlay.showSubtitle(
                    "المهمة: تحدّث مع القائد في الساحة",
                    "Quest: Speak with the commander",
                    SubtitleSlot.SECONDARY_QUEST_MENU,
                    5000L
                )
            }
            ACTION_REFRESH -> refreshOverlayMode()
            ACTION_NEW_TOKEN -> scope.launch {
                val t = SlwoTvApp.instance.settings.regenerateToken()
                registerNsd(t)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        active = null
        runCatching { server?.stop(300, 700) }
        nsdListener?.let { runCatching { nsdManager?.unregisterService(it) } }
        overlay.detach()
        scope.cancel()
        super.onDestroy()
    }

    private fun startAll() {
        val repo = SlwoTvApp.instance.settings
        scope.launch {
            val token = repo.getOrCreateToken()
            val ip = getLocalIp()
            val tvName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android TV" }
            val payload = PairingPayload(tvName, ip, ProtocolConstants.DEFAULT_WS_PORT, token)
            _state.update { it.copy(localIp = ip, token = token, pairingPayload = payload) }
            refreshOverlayMode()
            startServer(tvName)
            registerNsd(token, tvName, ip)
        }
        scope.launch {
            repo.configFlow.collect { cfg ->
                _state.update { it.copy(style = cfg) }
                overlay.updateStyle(cfg)
            }
        }
    }

    private fun startServer(tvName: String) {
        server = embeddedServer(CIO, port = ProtocolConstants.DEFAULT_WS_PORT, host = "0.0.0.0") {
            install(WebSockets) {
                pingPeriod = Duration.ofSeconds(10)
                timeout = Duration.ofSeconds(25)
            }
            routing {
                webSocket(ProtocolConstants.WS_PATH) {
                    var authed = false
                    try {
                        incoming.consumeEach { frame ->
                            if (frame !is Frame.Text) return@consumeEach
                            val msg = runCatching {
                                ProtocolJson.codec.decodeFromString(SlwoMessage.serializer(), frame.readText())
                            }.getOrNull() ?: return@consumeEach

                            when (msg) {
                                is SlwoMessage.AuthRequest -> {
                                    authed = msg.token == _state.value.token
                                    val reply = SlwoMessage.AuthResult(authed, tvName, if (authed) null else "رمز خاطئ")
                                    send(Frame.Text(ProtocolJson.codec.encodeToString(SlwoMessage.serializer(), reply)))
                                    if (authed) {
                                        _state.update { it.copy(connectedPhone = msg.deviceName) }
                                        overlay.showSubtitle("تم الربط بهاتف ${msg.deviceName}", "", SubtitleSlot.MAIN_DIALOGUE, 3000L)
                                    } else {
                                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid token"))
                                    }
                                }
                                is SlwoMessage.Ping -> {
                                    val pong = SlwoMessage.Pong(msg.sentAtMs)
                                    send(Frame.Text(ProtocolJson.codec.encodeToString(SlwoMessage.serializer(), pong)))
                                }
                                is SlwoMessage.SubtitleUpdate -> if (authed) {
                                    _state.update {
                                        if (msg.slot == SubtitleSlot.MAIN_DIALOGUE) it.copy(lastMainAr = msg.translatedArabic)
                                        else it.copy(lastSecAr = msg.translatedArabic)
                                    }
                                    overlay.showSubtitle(msg.translatedArabic, msg.originalText, msg.slot, msg.durationMs)
                                }
                                is SlwoMessage.ClearSubtitle -> if (authed) overlay.clear(msg.slot)
                                is SlwoMessage.UpdateOverlayConfig -> if (authed) {
                                    scope.launch { SlwoTvApp.instance.settings.saveConfig(msg.config) }
                                }
                                is SlwoMessage.ToggleVisibility -> if (authed) {
                                    scope.launch { SlwoTvApp.instance.settings.saveConfig(_state.value.style.copy(visible = msg.visible)) }
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        if (authed) _state.update { it.copy(connectedPhone = null) }
                    }
                }
            }
        }.start(wait = false)
    }

    private fun registerNsd(
        token: String,
        tvName: String = _state.value.pairingPayload?.tvName ?: "Android TV",
        ip: String = _state.value.localIp
    ) {
        _state.update { it.copy(token = token, pairingPayload = PairingPayload(tvName, ip, ProtocolConstants.DEFAULT_WS_PORT, token)) }
        nsdManager = getSystemService(Context.NSD_SERVICE) as? NsdManager
        nsdListener?.let { runCatching { nsdManager?.unregisterService(it) } }
        val info = NsdServiceInfo().apply {
            serviceName = "${ProtocolConstants.NSD_SERVICE_NAME_PREFIX}-${tvName.take(16)}"
            serviceType = ProtocolConstants.NSD_SERVICE_TYPE
            port = ProtocolConstants.DEFAULT_WS_PORT
            setAttribute("tvName", tvName)
            setAttribute("token", token)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(p0: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(p0: NsdServiceInfo, p1: Int) = Unit
            override fun onServiceUnregistered(p0: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(p0: NsdServiceInfo, p1: Int) = Unit
        }
        nsdListener = listener
        runCatching { nsdManager?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun refreshOverlayMode() {
        val canDraw = Settings.canDrawOverlays(this)
        val acc = SlwoAccessibilityService.isRunning
        val granted = canDraw || acc
        _state.update { it.copy(overlayGranted = granted) }
        if (canDraw) overlay.attach(useAccessibility = false)
        else if (acc) overlay.attach(useAccessibility = true)
    }

    private fun getLocalIp(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress ?: "127.0.0.1"
    }.getOrDefault("127.0.0.1")

    private fun buildNotification() = run {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel("slwo_tv", "Slwo games TV", NotificationManager.IMPORTANCE_LOW))
        }
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        NotificationCompat.Builder(this, "slwo_tv")
            .setContentTitle("Slwo games TV")
            .setContentText("جاهز لعرض الترجمة العربية فوق HDMI")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_TEST = "com.slwogames.tv.TEST"
        const val ACTION_REFRESH = "com.slwogames.tv.REFRESH"
        const val ACTION_NEW_TOKEN = "com.slwogames.tv.NEW_TOKEN"
        private val _state = MutableStateFlow(TvUiState())
        val state: StateFlow<TvUiState> = _state.asStateFlow()
        @Volatile private var active: TvOverlayService? = null

        fun start(context: Context) {
            val i = Intent(context, TvOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }
        fun send(context: Context, action: String) {
            val i = Intent(context, TvOverlayService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i) else context.startService(i)
        }
        fun notifyAccessibilityChanged() { active?.refreshOverlayMode() }
    }
}
