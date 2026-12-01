package com.slwogames.tv

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.slwogames.tv.overlay.TvOverlayService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TvOverlayService.start(this)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Color(0xFF00E5FF),
                        background = Color(0xFF070B14),
                        surface = Color(0xFF0F1626)
                    )
                ) {
                    val state by TvOverlayService.state.collectAsState()
                    val qrBmp = remember(state.pairingPayload) {
                        state.pairingPayload?.toQrString()?.let { makeQr(it) }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(listOf(Color(0xFF070B14), Color(0xFF0E172A))))
                            .padding(28.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        // QR & Pairing Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)),
                            border = BorderStroke(1.dp, Color(0xFF1E293B)),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.weight(0.36f)
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Slwo games TV", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color(0xFF00E5FF))
                                Text("امسح الرمز من تطبيق Slwo games", fontSize = 13.sp, color = Color(0xFF94A3B8))
                                Box(
                                    modifier = Modifier.size(190.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (qrBmp != null) Image(qrBmp.asImageBitmap(), "QR", Modifier.fillMaxSize())
                                }
                                Text("${state.localIp}:${state.port}", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFF64748B))
                                Text("رمز الربط: ${state.token}", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFACC15))
                                Text(
                                    text = if (state.connectedPhone != null) "● متصل بـ ${state.connectedPhone}" else "○ بانتظار اتصال الهاتف",
                                    color = if (state.connectedPhone != null) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedButton(onClick = { TvOverlayService.send(this@MainActivity, TvOverlayService.ACTION_NEW_TOKEN) }) {
                                    Text("تجديد الرمز")
                                }
                                Text("برمجة وإنشاء طاهر السلامة", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                        }

                        // HDMI Overlay + Controls
                        Column(
                            modifier = Modifier.weight(0.64f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = if (state.overlayGranted) Color(0xFF0B2520) else Color(0xFF2D1622)),
                                border = BorderStroke(1.dp, if (state.overlayGranted) Color(0xFF059669) else Color(0xFF9F1239)),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (state.overlayGranted) "العرض فوق مدخل HDMI: جاهز ومفعّل ✓" else "العرض فوق HDMI: يحتاج تفعيل الصلاحية",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (state.overlayGranted) Color(0xFF4ADE80) else Color(0xFFFCA5A5)
                                    )
                                    if (!state.overlayGranted) {
                                        Text(
                                            "adb shell appops set com.slwogames.tv SYSTEM_ALERT_WINDOW allow",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = Color(0xFFFDE047)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = { openPermissionSettings() }) { Text("فتح إعدادات الصلاحية") }
                                        OutlinedButton(onClick = { TvOverlayService.send(this@MainActivity, TvOverlayService.ACTION_REFRESH) }) { Text("تحديث") }
                                        OutlinedButton(onClick = { TvOverlayService.send(this@MainActivity, TvOverlayService.ACTION_TEST) }) { Text("تجربة المربعين") }
                                    }
                                }
                            }

                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)),
                                border = BorderStroke(1.dp, Color(0xFF1E293B)),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val cfg = state.style
                                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("تخصيص الترجمة العائمة (بالريموت)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { updateCfg(cfg.copy(visible = !cfg.visible)) }) {
                                            Text(if (cfg.visible) "الترجمة: ظاهرة" else "الترجمة: مخفية")
                                        }
                                        OutlinedButton(onClick = { updateCfg(cfg.copy(enableSecondaryBox = !cfg.enableSecondaryBox)) }) {
                                            Text(if (cfg.enableSecondaryBox) "مربع المهمات: مفعّل" else "مربع المهمات: مخفي")
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { updateCfg(cfg.copy(fontSizeSp = (cfg.fontSizeSp - 2f).coerceAtLeast(16f))) }) { Text("تصغير الخط (-)") }
                                        OutlinedButton(onClick = { updateCfg(cfg.copy(fontSizeSp = (cfg.fontSizeSp + 2f).coerceAtMost(48f))) }) { Text("تكبير الخط (${cfg.fontSizeSp.roundToInt()}+)") }
                                        OutlinedButton(onClick = { updateCfg(cfg.copy(positionYPercent = (cfg.positionYPercent - 0.05f).coerceAtLeast(0.15f))) }) { Text("رفع ↑") }
                                        OutlinedButton(onClick = { updateCfg(cfg.copy(positionYPercent = (cfg.positionYPercent + 0.05f).coerceAtMost(0.92f))) }) { Text("إنزال ↓") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        TvOverlayService.send(this, TvOverlayService.ACTION_REFRESH)
    }

    private fun updateCfg(c: com.slwogames.protocol.OverlayStyleConfig) {
        lifecycleScope.launch { SlwoTvApp.instance.settings.saveConfig(c) }
    }

    private fun openPermissionSettings() {
        val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        if (overlayIntent.resolveActivity(packageManager) != null) startActivity(overlayIntent)
        else startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun makeQr(content: String): Bitmap? = runCatching {
        val m = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 320, 320)
        Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 320) for (y in 0 until 320) {
                setPixel(x, y, if (m[x, y]) AndroidColor.parseColor("#070B14") else AndroidColor.WHITE)
            }
        }
    }.getOrNull()
}
