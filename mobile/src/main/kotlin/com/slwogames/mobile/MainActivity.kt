package com.slwogames.mobile

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.slwogames.mobile.data.GameCatalog
import com.slwogames.mobile.network.TvConnState
import com.slwogames.mobile.pipeline.SlwoPipelineService
import com.slwogames.mobile.ui.SlwoViewModel
import com.slwogames.protocol.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = Color(0xFF00E5FF),
                        secondary = Color(0xFF7C4DFF),
                        background = Color(0xFF070B14),
                        surface = Color(0xFF0F1626)
                    )
                ) {
                    val vm: SlwoViewModel = viewModel()
                    SlwoAppRoot(vm)
                }
            }
        }
    }
}

@Composable
fun SlwoAppRoot(vm: SlwoViewModel) {
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    val toast by vm.toast.collectAsState()
    LaunchedEffect(toast) { toast?.let { snack.showSnackbar(it); vm.clearToast() } }

    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0B111E)) {
                listOf(
                    Triple("home", "الرئيسية", Icons.Default.Home),
                    Triple("tv", "التلفزيون", Icons.Default.QrCodeScanner),
                    Triple("games", "الألعاب", Icons.Default.SportsEsports),
                    Triple("history", "السجل", Icons.Default.History),
                    Triple("settings", "الإعدادات", Icons.Default.Settings)
                ).forEach { (r, label, icon) ->
                    NavigationBarItem(
                        selected = route == r,
                        onClick = { nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = { Icon(icon, label) },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { SardHomeScreen(vm, onPickTv = { nav.navigate("tv") }, onPickGame = { nav.navigate("games") }, onSonyLogin = { nav.navigate("sony") }) }
            composable("tv") { TvPairScreen(vm) { nav.navigate("home") } }
            composable("games") { GamePickerScreen(vm) { nav.navigate("home") } }
            composable("sony") { SonyLoginScreen(vm) { nav.popBackStack() } }
            composable("history") { HistoryScreen(vm) }
            composable("settings") { SettingsScreen(vm) }
        }
    }
}

@Composable
fun SardHomeScreen(vm: SlwoViewModel, onPickTv: () -> Unit, onPickGame: () -> Unit, onSonyLogin: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val pipe by vm.pipeline.collectAsState()
    val tvState by vm.tvState.collectAsState()
    val tvName by vm.tvName.collectAsState()
    val context = LocalContext.current
    val game = GameCatalog.byId(settings.selectedGameId)
    var overlayVis by remember { mutableStateOf(true) }

    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            SlwoPipelineService.start(context, res.resultCode, res.data)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF070B14), Color(0xFF0B1222))))
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Slwo games", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color(0xFF00E5FF))
                Text("ترجمة ألعاب الكونسول على التلفزيون", fontSize = 12.sp, color = Color(0xFF94A3B8))
            }
            Surface(
                color = if (tvState == TvConnState.CONNECTED) Color(0xFF052E1C) else Color(0xFF2B1B17),
                shape = CircleShape,
                border = BorderStroke(1.dp, if (tvState == TvConnState.CONNECTED) Color(0xFF22C55E) else Color(0xFFF59E0B))
            ) {
                Text(
                    text = if (tvState == TvConnState.CONNECTED) "متصل بالـ TV" else "غير متصل",
                    color = if (tvState == TvConnState.CONNECTED) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                    fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Step 1: TV Pairing
        StepCard("1. اربط تلفزيونك", if (tvState == TvConnState.CONNECTED) "متصل بـ ${tvName ?: settings.pairedTv?.tvName}" else "امسح رمز QR من Slwo games TV", "ربط TV", onPickTv)

        // Step 2: Console + Sony Login
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), border = BorderStroke(1.dp, Color(0xFF1E293B)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. جهاز اللعب وحساب Sony", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsoleType.entries.forEach { c ->
                        FilterChip(selected = settings.consoleType == c, onClick = { vm.setConsole(c) }, label = { Text(c.labelAr, fontSize = 11.sp) })
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (settings.psnAccountIdBase64.isNotBlank()) "✓ تم ربط حساب Sony داخل التطبيق" else "سجّل دخول Sony أو افتح Chiaki-Up",
                        fontSize = 12.sp, color = if (settings.psnAccountIdBase64.isNotBlank()) Color(0xFF4ADE80) else Color(0xFF94A3B8),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = onSonyLogin, shape = RoundedCornerShape(10.dp)) { Text("دخول Sony", fontSize = 12.sp) }
                }
            }
        }

        // Step 3: Game Selection + Dual Box
        StepCard("3. اختر لعبتك", "${game.title} (${game.genreAr})", "تغيير اللعبة", onPickGame)

        // Secondary Box + Demo Switch
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), border = BorderStroke(1.dp, Color(0xFF1E293B)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("مربع ثاني لترجمة المهمات والقوائم", fontSize = 13.sp, color = Color.White)
                    Switch(checked = settings.enableSecondaryBox, onCheckedChange = { vm.setSecondaryBox(it) })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("وضع التجربة (بدون شاشة لعبة)", fontSize = 13.sp, color = Color(0xFF94A3B8))
                    Switch(checked = settings.useDemoSimulator, onCheckedChange = { vm.setDemoMode(it) })
                }
            }
        }

        // Hero Start Button
        Button(
            onClick = {
                if (pipe.running) {
                    SlwoPipelineService.stop(context)
                } else if (settings.useDemoSimulator) {
                    SlwoPipelineService.start(context)
                } else {
                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    captureLauncher.launch(mpm.createScreenCaptureIntent())
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = if (pipe.running) Color(0xFFE11D48) else Color(0xFF00B4D8)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text(if (pipe.running) "إيقاف الترجمة" else "ابدأ الترجمة الآن", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }

        // Live Dual Preview
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), border = BorderStroke(1.dp, Color(0xFF1E293B)), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("الترجمة الفورية", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF00E5FF))
                    Text("${pipe.latencyMs}ms • ${pipe.framesCount} إطار", fontSize = 11.sp, color = Color(0xFF64748B))
                }
                Text(pipe.lastMainAr.ifBlank { "بانتظار حوار اللعبة..." }, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                if (pipe.lastSecAr.isNotBlank()) {
                    Text("المهمة: ${pipe.lastSecAr}", fontSize = 13.sp, color = Color(0xFF38BDF8))
                }
            }
        }

        OutlinedButton(
            onClick = { overlayVis = !overlayVis; vm.toggleTvOverlay(overlayVis) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (overlayVis) "إخفاء الترجمة على التلفزيون" else "إظهار الترجمة على التلفزيون")
        }

        Text(
            text = "برمجة وإنشاء طاهر السلامة",
            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B),
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )
    }
}

@Composable
private fun StepCard(title: String, subtitle: String, btnText: String, onClick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), border = BorderStroke(1.dp, Color(0xFF1E293B)), shape = RoundedCornerShape(20.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                Text(subtitle, fontSize = 12.sp, color = Color(0xFF94A3B8))
            }
            OutlinedButton(onClick = onClick, shape = RoundedCornerShape(12.dp)) { Text(btnText, color = Color(0xFF00E5FF)) }
        }
    }
}

@Composable
fun GamePickerScreen(vm: SlwoViewModel, onDone: () -> Unit) {
    val settings by vm.settings.collectAsState()
    var query by remember { mutableStateOf("") }
    val list = GameCatalog.games.filter { query.isBlank() || it.title.contains(query, true) || it.genreAr.contains(query) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("اختر لعبتك", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("ابحث عن اسم اللعبة...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { g ->
                val sel = g.id == settings.selectedGameId
                Card(
                    onClick = { vm.setGame(g.id); onDone() },
                    colors = CardDefaults.cardColors(containerColor = if (sel) Color(0xFF102A43) else Color(0xFF0F1626)),
                    border = BorderStroke(1.dp, if (sel) Color(0xFF00E5FF) else Color(0xFF1E293B)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(g.title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                        Text(g.genreAr, fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                }
            }
        }
    }
}

@Composable
fun SonyLoginScreen(vm: SlwoViewModel, onBack: () -> Unit) {
    var manualB64 by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("تسجيل دخول Sony الرسمي (بدون مواقع خارجية)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            if (url.contains("redirect") && url.contains("code=")) {
                                vm.savePsnId("PSN_OAUTH_READY")
                                onBack()
                                return true
                            }
                            return false
                        }
                    }
                    loadUrl("https://my.account.sony.com/")
                }
            }
        )
        OutlinedTextField(value = manualB64, onValueChange = { manualB64 = it }, label = { Text("أو الصق PSN Base64 ID هنا") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(onClick = { if (manualB64.isNotBlank()) vm.savePsnId(manualB64); onBack() }, modifier = Modifier.fillMaxWidth()) {
            Text("حفظ والعودة")
        }
    }
}

@Composable
fun TvPairScreen(vm: SlwoViewModel, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val tvs by vm.discoveredTvs.collectAsState()
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    var ip by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var scanned by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { vm.startDiscovery(); onDispose { vm.stopDiscovery() } }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14)).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("ربط Slwo games TV", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        if (hasCam) {
            AndroidView(modifier = Modifier.fillMaxWidth().height(220.dp), factory = { c ->
                val pv = PreviewView(c)
                val exec = Executors.newSingleThreadExecutor()
                val scanner = BarcodeScanning.getClient()
                ProcessCameraProvider.getInstance(c).apply {
                    addListener({
                        val prov = get()
                        val prev = Preview.Builder().build().also { it.surfaceProvider = pv.surfaceProvider }
                        val ana = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                        ana.setAnalyzer(exec) { proxy ->
                            val img = proxy.image
                            if (img != null && !scanned) {
                                scanner.process(InputImage.fromMediaImage(img, proxy.imageInfo.rotationDegrees))
                                    .addOnSuccessListener { list ->
                                        val p = list.firstOrNull()?.rawValue?.let { PairingPayload.fromQrString(it) }
                                        if (p != null) { scanned = true; vm.pairTv(p); onDone() }
                                    }.addOnCompleteListener { proxy.close() }
                            } else proxy.close()
                        }
                        runCatching { prov.unbindAll(); prov.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, prev, ana) }
                    }, ContextCompat.getMainExecutor(c))
                }
                pv
            })
        } else {
            Button(onClick = { camPerm.launch(Manifest.permission.CAMERA) }) { Text("السماح بالكاميرا لمسح QR") }
        }

        tvs.forEach { tv ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column { Text(tv.tvName, color = Color.White, fontWeight = FontWeight.Bold); Text("${tv.host}:${tv.port}", fontSize = 12.sp, color = Color(0xFF94A3B8)) }
                    Button(onClick = { vm.pairTv(tv); onDone() }) { Text("اتصال") }
                }
            }
        }

        OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP التلفزيون يدوياً") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("رمز الربط (6 أرقام)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { if (ip.isNotBlank() && token.isNotBlank()) { vm.pairTv(PairingPayload("Slwo games TV", ip.trim(), ProtocolConstants.DEFAULT_WS_PORT, token.trim())); onDone() } }, modifier = Modifier.fillMaxWidth()) {
            Text("ربط يدوي")
        }
    }
}

@Composable
fun HistoryScreen(vm: SlwoViewModel) {
    val items by vm.history.collectAsState()
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("سجل الترجمات", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
            TextButton(onClick = { vm.clearHistory() }) { Text("مسح", color = Color(0xFFFCA5A5)) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { it ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1626)), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(it.translatedArabic, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                        Text(it.originalEnglish, fontSize = 12.sp, color = Color(0xFF94A3B8))
                        Text("${it.gameTitle} • ${it.providerName}", fontSize = 11.sp, color = Color(0xFF64748B))
                        OutlinedButton(onClick = { vm.retranslate(it) }) { Text("إعادة الترجمة وإرسالها للـ TV") }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: SlwoViewModel) {
    val s by vm.settings.collectAsState()
    var style by remember(s.translationStyle) { mutableStateOf(s.translationStyle) }
    var prov by remember(s.translationProvider) { mutableStateOf(s.translationProvider) }
    var url by remember(s.cloudUrl) { mutableStateOf(s.cloudUrl) }
    var model by remember(s.cloudModel) { mutableStateOf(s.cloudModel) }
    var key by remember(s.cloudKey) { mutableStateOf(s.cloudKey) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14)).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("إعدادات الترجمة", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
        TranslationStyle.entries.forEach { st ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = style == st, onClick = { style = st })
                Column { Text(st.displayNameAr, color = Color.White); Text(st.descriptionAr, fontSize = 11.sp, color = Color(0xFF94A3B8)) }
            }
        }
        HorizontalDivider(color = Color(0xFF1E293B))
        TranslationProvider.entries.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = prov == p, onClick = { prov = p })
                Text(p.displayNameAr, color = Color.White)
            }
        }
        if (prov == TranslationProvider.DEEPSEEK_OR_OPENAI) {
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("API URL (DeepSeek / OpenAI)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("API Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        Button(onClick = { vm.saveTranslation(style, prov, url, model, key) }, modifier = Modifier.fillMaxWidth()) { Text("حفظ الإعدادات") }
    }
}
