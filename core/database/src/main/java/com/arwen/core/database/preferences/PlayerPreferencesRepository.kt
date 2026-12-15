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

data class PlayerPreferences(
    val voiceId: String = DEFAULT_VOICE_ID,
    val speechRate: Float = DEFAULT_SPEECH_RATE,
    val autoScrollEnabled: Boolean = true,
) {
    companion object {
        const val DEFAULT_VOICE_ID = "if_sara"
        const val DEFAULT_SPEECH_RATE = 1.0f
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
    }

    val preferences: Flow<PlayerPreferences> = context.playerPreferencesDataStore.data.map { prefs ->
        PlayerPreferences(
            voiceId = prefs[Keys.VOICE_ID] ?: PlayerPreferences.DEFAULT_VOICE_ID,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: PlayerPreferences.DEFAULT_SPEECH_RATE)
                .coerceIn(0.75f, 2.0f),
            autoScrollEnabled = prefs[Keys.AUTO_SCROLL] ?: true,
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
}
