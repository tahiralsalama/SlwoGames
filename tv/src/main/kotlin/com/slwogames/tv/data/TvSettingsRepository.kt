package com.slwogames.tv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.slwogames.protocol.OverlayStyleConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

private val Context.tvStore by preferencesDataStore(name = "slwogames_tv_prefs")

class TvSettingsRepository(private val context: Context) {
    private object K {
        val TOKEN = stringPreferencesKey("token")
        val VISIBLE = booleanPreferencesKey("visible")
        val FONT_SIZE = floatPreferencesKey("font_size")
        val TEXT_COLOR = stringPreferencesKey("text_color")
        val BG_COLOR = stringPreferencesKey("bg_color")
        val BG_ALPHA = floatPreferencesKey("bg_alpha")
        val POS_X = floatPreferencesKey("pos_x")
        val POS_Y = floatPreferencesKey("pos_y")
        val MAX_LINES = intPreferencesKey("max_lines")
        val SHOW_EN = booleanPreferencesKey("show_en")
        val SECONDARY = booleanPreferencesKey("secondary_box")
    }

    val configFlow: Flow<OverlayStyleConfig> = context.tvStore.data.map { p ->
        OverlayStyleConfig(
            visible = p[K.VISIBLE] ?: true,
            fontSizeSp = p[K.FONT_SIZE] ?: 26f,
            textColorHex = p[K.TEXT_COLOR] ?: "#FFFFFF",
            backgroundColorHex = p[K.BG_COLOR] ?: "#0A0E17",
            backgroundAlpha = p[K.BG_ALPHA] ?: 0.80f,
            positionXPercent = p[K.POS_X] ?: 0.50f,
            positionYPercent = p[K.POS_Y] ?: 0.86f,
            maxLines = p[K.MAX_LINES] ?: 3,
            showOriginalEnglish = p[K.SHOW_EN] ?: false,
            enableSecondaryBox = p[K.SECONDARY] ?: true
        )
    }

    suspend fun getOrCreateToken(): String {
        val existing = context.tvStore.data.first()[K.TOKEN]
        if (!existing.isNullOrBlank()) return existing
        val t = (100000 + SecureRandom().nextInt(900000)).toString()
        context.tvStore.edit { it[K.TOKEN] = t }
        return t
    }

    suspend fun regenerateToken(): String {
        val t = (100000 + SecureRandom().nextInt(900000)).toString()
        context.tvStore.edit { it[K.TOKEN] = t }
        return t
    }

    suspend fun saveConfig(c: OverlayStyleConfig) {
        context.tvStore.edit { p ->
            p[K.VISIBLE] = c.visible
            p[K.FONT_SIZE] = c.fontSizeSp.coerceIn(16f, 48f)
            p[K.TEXT_COLOR] = c.textColorHex
            p[K.BG_COLOR] = c.backgroundColorHex
            p[K.BG_ALPHA] = c.backgroundAlpha.coerceIn(0f, 1f)
            p[K.POS_X] = c.positionXPercent.coerceIn(0.1f, 0.9f)
            p[K.POS_Y] = c.positionYPercent.coerceIn(0.1f, 0.92f)
            p[K.MAX_LINES] = c.maxLines.coerceIn(1, 5)
            p[K.SHOW_EN] = c.showOriginalEnglish
            p[K.SECONDARY] = c.enableSecondaryBox
        }
    }
}
