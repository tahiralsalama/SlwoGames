package com.slwogames.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object ProtocolConstants {
    const val PROTOCOL_VERSION = 2
    const val DEFAULT_WS_PORT = 8765
    const val WS_PATH = "/slwogames"
    const val NSD_SERVICE_TYPE = "_slwogames._tcp."
    const val NSD_SERVICE_NAME_PREFIX = "SlwoGamesTV"
    const val HEARTBEAT_INTERVAL_MS = 5_000L
}

object ProtocolJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }
}

@Serializable
enum class ConsoleType(val labelAr: String) {
    PS5("PlayStation 5"),
    PS4("PlayStation 4"),
    XBOX("Xbox Series X|S")
}

@Serializable
enum class TranslationStyle(val displayNameAr: String, val descriptionAr: String) {
    MSA_NATURAL("العربية الفصحى السلسة", "ترجمة احترافية تفهم سياق اللعبة وحواراتها"),
    CONCISE_ACTION("ترجمة سريعة مختصرة", "جمل قصيرة وسريعة القراءة أثناء القتال"),
    MSA_LITERAL("فصحى دقيقة", "تحافظ على المصطلحات الأصلية بدقة")
}

@Serializable
enum class TranslationProvider(val displayNameAr: String) {
    ML_KIT_OFFLINE("محرك محلي مجاني (بدون إنترنت)"),
    DEEPSEEK_OR_OPENAI("محرك ذكاء اصطناعي سياقي (DeepSeek / OpenAI)")
}

@Serializable
data class OverlayStyleConfig(
    val visible: Boolean = true,
    val fontSizeSp: Float = 26f,
    val textColorHex: String = "#FFFFFF",
    val backgroundColorHex: String = "#0A0E17",
    val backgroundAlpha: Float = 0.80f,
    val positionXPercent: Float = 0.50f,
    val positionYPercent: Float = 0.86f,
    val maxLines: Int = 3,
    val showOriginalEnglish: Boolean = false,
    val enableSecondaryBox: Boolean = true,
    val autoHideSeconds: Int = 8
)

@Serializable
data class PairingPayload(
    val tvName: String,
    val host: String,
    val port: Int = ProtocolConstants.DEFAULT_WS_PORT,
    val token: String,
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION
) {
    fun toQrString(): String = ProtocolJson.codec.encodeToString(serializer(), this)
    companion object {
        fun fromQrString(raw: String): PairingPayload? = runCatching {
            ProtocolJson.codec.decodeFromString(serializer(), raw.trim())
        }.getOrNull()
    }
}

@Serializable
enum class SubtitleSlot { MAIN_DIALOGUE, SECONDARY_QUEST_MENU }

@Serializable
sealed class SlwoMessage {
    @Serializable @SerialName("auth")
    data class AuthRequest(val token: String, val deviceName: String) : SlwoMessage()

    @Serializable @SerialName("auth_result")
    data class AuthResult(val accepted: Boolean, val tvName: String, val reason: String? = null) : SlwoMessage()

    @Serializable @SerialName("subtitle")
    data class SubtitleUpdate(
        val id: String,
        val originalText: String,
        val translatedArabic: String,
        val slot: SubtitleSlot = SubtitleSlot.MAIN_DIALOGUE,
        val gameName: String = "",
        val durationMs: Long = 7_500L
    ) : SlwoMessage()

    @Serializable @SerialName("clear_subtitle")
    data class ClearSubtitle(val slot: SubtitleSlot = SubtitleSlot.MAIN_DIALOGUE) : SlwoMessage()

    @Serializable @SerialName("overlay_config")
    data class UpdateOverlayConfig(val config: OverlayStyleConfig) : SlwoMessage()

    @Serializable @SerialName("toggle_visibility")
    data class ToggleVisibility(val visible: Boolean) : SlwoMessage()

    @Serializable @SerialName("ping")
    data class Ping(val sentAtMs: Long = System.currentTimeMillis()) : SlwoMessage()

    @Serializable @SerialName("pong")
    data class Pong(val sentAtMs: Long) : SlwoMessage()
}
