package com.arwen.core.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.playerPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "arwen_player_preferences",
)

enum class ReaderTheme(val label: String) {
    SYSTEM("Sistema"),
    PAPER("Carta"),
    SEPIA("Seppia"),
    OLED_DARK("Nero OLED");

    companion object {
        fun fromName(name: String?): ReaderTheme =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class PlayerPreferences(
    val voiceId: String = DEFAULT_VOICE_ID,
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val autoScrollEnabled: Boolean = true,
    val dualVoiceEnabled: Boolean = false,
    val readerTheme: ReaderTheme = ReaderTheme.SYSTEM,
    val readerFontSizeSp: Float = DEFAULT_FONT_SIZE_SP,
    val readerLineHeightMultiplier: Float = DEFAULT_LINE_HEIGHT,
    val readerUseSerifFont: Boolean = true,
) {
    companion object {
        const val DEFAULT_VOICE_ID = "if_sara"
        const val DEFAULT_SPEECH_RATE = 1.0f
        const val DEFAULT_FONT_SIZE_SP = 18f
        const val DEFAULT_LINE_HEIGHT = 1.55f
    }
}

@Singleton
class PlayerPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val VOICE_ID = stringPreferencesKey("voice_id")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val AUTO_SCROLL = booleanPreferencesKey("auto_scroll")
        val DUAL_VOICE = booleanPreferencesKey("dual_voice_enabled")
        val READER_THEME = stringPreferencesKey("reader_theme")
        val FONT_SIZE_SP = floatPreferencesKey("reader_font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val USE_SERIF = booleanPreferencesKey("reader_use_serif")
    }

    val preferences: Flow<PlayerPreferences> = context.playerPreferencesDataStore.data.map { prefs ->
        PlayerPreferences(
            voiceId = prefs[Keys.VOICE_ID] ?: PlayerPreferences.DEFAULT_VOICE_ID,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: PlayerPreferences.DEFAULT_SPEECH_RATE)
                .coerceIn(0.75f, 2.0f),
            autoScrollEnabled = prefs[Keys.AUTO_SCROLL] ?: true,
            dualVoiceEnabled = prefs[Keys.DUAL_VOICE] ?: false,
            readerTheme = ReaderTheme.fromName(prefs[Keys.READER_THEME]),
            readerFontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: PlayerPreferences.DEFAULT_FONT_SIZE_SP)
                .coerceIn(15f, 24f),
            readerLineHeightMultiplier = (prefs[Keys.LINE_HEIGHT] ?: PlayerPreferences.DEFAULT_LINE_HEIGHT)
                .coerceIn(1.3f, 1.8f),
            readerUseSerifFont = prefs[Keys.USE_SERIF] ?: true,
        )
    }

    suspend fun setVoiceId(voiceId: String) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.VOICE_ID] = voiceId
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 2.0f)
        }
    }

    suspend fun setAutoScrollEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.AUTO_SCROLL] = enabled
        }
    }

    suspend fun setDualVoiceEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.DUAL_VOICE] = enabled
        }
    }

    suspend fun setReaderTheme(theme: ReaderTheme) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.READER_THEME] = theme.name
        }
    }

    suspend fun setReaderFontSizeSp(sizeSp: Float) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(15f, 24f)
        }
    }

    suspend fun setReaderLineHeightMultiplier(multiplier: Float) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.LINE_HEIGHT] = multiplier.coerceIn(1.3f, 1.8f)
        }
    }

    suspend fun setReaderUseSerifFont(useSerif: Boolean) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.USE_SERIF] = useSerif
        }
    }
}
