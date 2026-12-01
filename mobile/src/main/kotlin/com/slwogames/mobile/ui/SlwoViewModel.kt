package com.slwogames.mobile.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.slwogames.mobile.SlwoMobileApp
import com.slwogames.mobile.data.MobileSettings
import com.slwogames.mobile.data.TranslationItem
import com.slwogames.mobile.pipeline.SlwoPipelineService
import com.slwogames.protocol.ConsoleType
import com.slwogames.protocol.PairingPayload
import com.slwogames.protocol.SubtitleSlot
import com.slwogames.protocol.TranslationProvider
import com.slwogames.protocol.TranslationStyle
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SlwoViewModel(app: Application) : AndroidViewModel(app) {
    private val slwo = SlwoMobileApp.instance
    val settings = slwo.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, MobileSettings())
    val pipeline = SlwoPipelineService.state
    val tvState = slwo.tvClient.state
    val tvName = slwo.tvClient.tvName
    val discoveredTvs = slwo.nsd.tvs
    val history = slwo.db.dao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    fun pairTv(p: PairingPayload) = viewModelScope.launch {
        slwo.settings.saveTv(p)
        slwo.tvClient.connect(p)
        _toast.value = "تم الربط بـ ${p.tvName}"
    }
    fun startDiscovery() = slwo.nsd.start()
    fun stopDiscovery() = slwo.nsd.stop()
    fun setConsole(c: ConsoleType) = viewModelScope.launch { slwo.settings.saveConsole(c) }
    fun setGame(id: String) = viewModelScope.launch { slwo.settings.saveGame(id) }
    fun setSecondaryBox(on: Boolean) = viewModelScope.launch { slwo.settings.setSecondaryBox(on) }
    fun setDemoMode(on: Boolean) = viewModelScope.launch { slwo.settings.setDemoMode(on) }
    fun savePsnId(b64: String) = viewModelScope.launch {
        slwo.settings.savePsnId(b64)
        _toast.value = "تم حفظ معرّف PSN بنجاح"
    }
    fun toggleTvOverlay(v: Boolean) = viewModelScope.launch { slwo.tvClient.sendToggle(v) }
    fun saveTranslation(s: TranslationStyle, p: TranslationProvider, u: String, m: String, k: String) = viewModelScope.launch {
        slwo.settings.saveTranslation(s, p, u, m, k)
        _toast.value = "تم حفظ إعدادات الترجمة"
    }
    fun retranslate(item: TranslationItem) = viewModelScope.launch {
        val s = settings.value
        val (ar, prov) = slwo.translator.translate(item.originalEnglish, item.gameTitle, s.translationStyle, s.translationProvider, s.cloudUrl, s.cloudModel, s.cloudKey, bypassCache = true)
        slwo.db.dao().updateArabic(item.id, ar, prov)
        slwo.tvClient.sendSubtitle(item.originalEnglish, ar, SubtitleSlot.MAIN_DIALOGUE, item.gameTitle)
        _toast.value = "تمت إعادة الترجمة وإرسالها للتلفزيون"
    }
    fun clearHistory() = viewModelScope.launch { slwo.db.dao().clearAll() }
    fun clearToast() { _toast.value = null }
}
