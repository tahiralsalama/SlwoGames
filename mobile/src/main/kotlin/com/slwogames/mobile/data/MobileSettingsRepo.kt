package com.slwogames.mobile.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.slwogames.protocol.ConsoleType
import com.slwogames.protocol.PairingPayload
import com.slwogames.protocol.ProtocolConstants
import com.slwogames.protocol.TranslationProvider
import com.slwogames.protocol.TranslationStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mobileStore by preferencesDataStore(name = "slwogames_mobile_prefs")

data class MobileSettings(
    val pairedTv: PairingPayload? = null,
    val consoleType: ConsoleType = ConsoleType.PS5,
    val selectedGameId: String = "generic",
    val psnAccountIdBase64: String = "",
    val enableSecondaryBox: Boolean = true,
    val useDemoSimulator: Boolean = false,
    val translationStyle: TranslationStyle = TranslationStyle.MSA_NATURAL,
    val translationProvider: TranslationProvider = TranslationProvider.ML_KIT_OFFLINE,
    val cloudUrl: String = "https://api.deepseek.com/v1/chat/completions",
    val cloudModel: String = "deepseek-chat",
    val cloudKey: String = "",
    val ocrIntervalMs: Long = 450L
)

class MobileSettingsRepo(private val context: Context) {
    private object K {
        val TV_NAME = stringPreferencesKey("tv_name")
        val TV_HOST = stringPreferencesKey("tv_host")
        val TV_PORT = intPreferencesKey("tv_port")
        val TV_TOKEN = stringPreferencesKey("tv_token")
        val CONSOLE = stringPreferencesKey("console_type")
        val GAME_ID = stringPreferencesKey("selected_game_id")
        val PSN_ID = stringPreferencesKey("psn_id_b64")
        val SEC_BOX = booleanPreferencesKey("enable_sec_box")
        val DEMO = booleanPreferencesKey("demo_mode")
        val STYLE = stringPreferencesKey("style")
        val PROVIDER = stringPreferencesKey("provider")
        val CLOUD_URL = stringPreferencesKey("cloud_url")
        val CLOUD_MODEL = stringPreferencesKey("cloud_model")
        val CLOUD_KEY = stringPreferencesKey("cloud_key")
        val OCR_MS = longPreferencesKey("ocr_ms")
    }

    val flow: Flow<MobileSettings> = context.mobileStore.data.map { p ->
        val host = p[K.TV_HOST].orEmpty()
        val token = p[K.TV_TOKEN].orEmpty()
        val tv = if (host.isNotBlank() && token.isNotBlank()) {
            PairingPayload(p[K.TV_NAME] ?: "Slwo games TV", host, p[K.TV_PORT] ?: ProtocolConstants.DEFAULT_WS_PORT, token)
        } else null

        MobileSettings(
            pairedTv = tv,
            consoleType = runCatching { ConsoleType.valueOf(p[K.CONSOLE] ?: ConsoleType.PS5.name) }.getOrDefault(ConsoleType.PS5),
            selectedGameId = p[K.GAME_ID] ?: "generic",
            psnAccountIdBase64 = p[K.PSN_ID].orEmpty(),
            enableSecondaryBox = p[K.SEC_BOX] ?: true,
            useDemoSimulator = p[K.DEMO] ?: false,
            translationStyle = runCatching { TranslationStyle.valueOf(p[K.STYLE] ?: TranslationStyle.MSA_NATURAL.name) }.getOrDefault(TranslationStyle.MSA_NATURAL),
            translationProvider = runCatching { TranslationProvider.valueOf(p[K.PROVIDER] ?: TranslationProvider.ML_KIT_OFFLINE.name) }.getOrDefault(TranslationProvider.ML_KIT_OFFLINE),
            cloudUrl = p[K.CLOUD_URL] ?: "https://api.deepseek.com/v1/chat/completions",
            cloudModel = p[K.CLOUD_MODEL] ?: "deepseek-chat",
            cloudKey = p[K.CLOUD_KEY].orEmpty(),
            ocrIntervalMs = p[K.OCR_MS] ?: 450L
        )
    }

    suspend fun saveTv(payload: PairingPayload) = context.mobileStore.edit {
        it[K.TV_NAME] = payload.tvName; it[K.TV_HOST] = payload.host
        it[K.TV_PORT] = payload.port; it[K.TV_TOKEN] = payload.token
    }

    suspend fun saveConsole(console: ConsoleType) = context.mobileStore.edit { it[K.CONSOLE] = console.name }
    suspend fun saveGame(gameId: String) = context.mobileStore.edit { it[K.GAME_ID] = gameId }
    suspend fun savePsnId(b64: String) = context.mobileStore.edit { it[K.PSN_ID] = b64.trim() }
    suspend fun setSecondaryBox(enabled: Boolean) = context.mobileStore.edit { it[K.SEC_BOX] = enabled }
    suspend fun setDemoMode(enabled: Boolean) = context.mobileStore.edit { it[K.DEMO] = enabled }

    suspend fun saveTranslation(
        style: TranslationStyle,
        provider: TranslationProvider,
        url: String,
        model: String,
        key: String
    ) = context.mobileStore.edit {
        it[K.STYLE] = style.name
        it[K.PROVIDER] = provider.name
        it[K.CLOUD_URL] = url.trim()
        it[K.CLOUD_MODEL] = model.trim()
        it[K.CLOUD_KEY] = key.trim()
    }
}
