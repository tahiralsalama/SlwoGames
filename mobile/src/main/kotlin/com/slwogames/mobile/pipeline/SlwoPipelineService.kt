package com.slwogames.mobile.pipeline

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.slwogames.mobile.MainActivity
import com.slwogames.mobile.SlwoMobileApp
import com.slwogames.mobile.capture.ScreenCaptureEngine
import com.slwogames.mobile.data.GameCatalog
import com.slwogames.mobile.data.MobileSettings
import com.slwogames.mobile.data.TranslationItem
import com.slwogames.mobile.network.TvConnState
import com.slwogames.mobile.ocr.DualZoneOcrEngine
import com.slwogames.mobile.ocr.SubtitleDeduplicator
import com.slwogames.protocol.SubtitleSlot
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class PipelineState(
    val running: Boolean = false,
    val lastMainEn: String = "",
    val lastMainAr: String = "",
    val lastSecAr: String = "",
    val latencyMs: Long = 0L,
    val framesCount: Int = 0
)

class SlwoPipelineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var capture: ScreenCaptureEngine? = null
    private val ocr = DualZoneOcrEngine()
    private val mainDedup = SubtitleDeduplicator()
    private val secDedup = SubtitleDeduplicator()
    private var settings = MobileSettings()
    private var demoJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        startFg(false, "Slwo games جاهز")
        scope.launch { SlwoMobileApp.instance.settings.flow.collect { settings = it } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
                }
                begin(code, data)
            }
            ACTION_STOP -> { stopAll(); stopSelf() }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() { stopAll(); ocr.close(); scope.cancel(); super.onDestroy() }

    private fun begin(code: Int, data: Intent?) {
        val app = SlwoMobileApp.instance
        mainDedup.reset(); secDedup.reset()
        _state.update { it.copy(running = true) }

        scope.launch {
            settings = app.settings.flow.first()
            app.translator.warmUp()
            settings.pairedTv?.let { if (app.tvClient.state.value == TvConnState.DISCONNECTED) app.tvClient.connect(it) }

            if (!settings.useDemoSimulator && code == Activity.RESULT_OK && data != null) {
                startFg(true, "Slwo games يترجم شاشة اللعبة الآن...")
                val cap = ScreenCaptureEngine(this@SlwoPipelineService) { bmp -> scope.launch { handleFrame(bmp) } }
                capture = cap
                cap.start(code, data, settings.ocrIntervalMs)
            } else {
                startDemo()
            }
        }
    }

    private fun startDemo() {
        val samples = listOf(
            "Hold your ground! The ancient gate is opening." to "Quest: Defend the northern gate",
            "We must reach the tower before nightfall." to "Tip: Press Triangle to parry attacks",
            "Speak with the merchant at the harbor camp." to "Objective Updated: Harbor Camp"
        )
        demoJob = scope.launch {
            var i = 0
            while (isActive) {
                val (mainEn, secEn) = samples[i % samples.size]
                val bmp = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.drawColor(Color.parseColor("#0F172A"))
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 34f; textAlign = Paint.Align.CENTER }
                c.drawText(secEn, 340f, 95f, p)
                c.drawText(mainEn, 640f, 620f, p)
                handleFrame(bmp)
                i++
                delay(3500L)
            }
        }
    }

    private suspend fun handleFrame(bmp: Bitmap) {
        val t0 = System.currentTimeMillis()
        val game = GameCatalog.byId(settings.selectedGameId)
        val out = ocr.extract(bmp, game.mainRoiTop, game.mainRoiBottom, settings.enableSecondaryBox, game.secondaryRoiTop, game.secondaryRoiBottom)
        bmp.recycle()
        _state.update { it.copy(framesCount = it.framesCount + 1) }

        val app = SlwoMobileApp.instance
        out.mainDialogue?.let { en ->
            if (mainDedup.shouldEmit(en)) {
                val (ar, prov) = app.translator.translate(en, game.title, settings.translationStyle, settings.translationProvider, settings.cloudUrl, settings.cloudModel, settings.cloudKey)
                val dt = System.currentTimeMillis() - t0
                _state.update { it.copy(lastMainEn = en, lastMainAr = ar, latencyMs = dt) }
                app.tvClient.sendSubtitle(en, ar, SubtitleSlot.MAIN_DIALOGUE, game.title)
                app.db.dao().insert(TranslationItem(gameTitle = game.title, originalEnglish = en, translatedArabic = ar, slotName = "حوار رئيسي", providerName = prov))
            }
        }
        out.secondaryQuestOrMenu?.let { secEn ->
            if (settings.enableSecondaryBox && secDedup.shouldEmit(secEn)) {
                val (secAr, _) = app.translator.translate(secEn, game.title, settings.translationStyle, settings.translationProvider, settings.cloudUrl, settings.cloudModel, settings.cloudKey)
                _state.update { it.copy(lastSecAr = secAr) }
                app.tvClient.sendSubtitle(secEn, secAr, SubtitleSlot.SECONDARY_QUEST_MENU, game.title)
            }
        }
    }

    private fun stopAll() {
        demoJob?.cancel(); demoJob = null
        capture?.stop(); capture = null
        _state.update { it.copy(running = false) }
    }

    private fun startFg(proj: Boolean, text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) nm.createNotificationChannel(NotificationChannel("slwo_mob", "Slwo games", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "slwo_mob")
            .setContentTitle("Slwo games").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass).setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (proj) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(5051, n, type)
        } else startForeground(5051, n)
    }

    companion object {
        const val ACTION_START = "com.slwogames.mobile.START"
        const val ACTION_STOP = "com.slwogames.mobile.STOP"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private val _state = MutableStateFlow(PipelineState())
        val state: StateFlow<PipelineState> = _state.asStateFlow()

        fun start(ctx: Context, code: Int = Activity.RESULT_CANCELED, data: Intent? = null) {
            val i = Intent(ctx, SlwoPipelineService::class.java).setAction(ACTION_START).putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, SlwoPipelineService::class.java).setAction(ACTION_STOP)) }
    }
}
