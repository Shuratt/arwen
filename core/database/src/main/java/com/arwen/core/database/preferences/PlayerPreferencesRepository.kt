package com.arwen.core.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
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

data class ReadingPreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val voiceId: String = PlayerPreferences.DEFAULT_VOICE_ID,
    val speechRate: Float = PlayerPreferences.DEFAULT_SPEECH_RATE,
    val dualVoiceEnabled: Boolean = false,
    val pauseClauseMs: Long = PlayerPreferences.DEFAULT_PAUSE_CLAUSE_MS,
    val pauseSentenceMs: Long = PlayerPreferences.DEFAULT_PAUSE_SENTENCE_MS,
    val pauseExclamationQuestionMs: Long = PlayerPreferences.DEFAULT_PAUSE_EXCLAMATION_QUESTION_MS,
    val pauseDialogueTurnMs: Long = PlayerPreferences.DEFAULT_PAUSE_DIALOGUE_TURN_MS,
    val pauseEllipsisMs: Long = PlayerPreferences.DEFAULT_PAUSE_ELLIPSIS_MS,
    val pauseParagraphMs: Long = PlayerPreferences.DEFAULT_PAUSE_PARAGRAPH_MS,
    val pauseChapterTitleMs: Long = PlayerPreferences.DEFAULT_PAUSE_CHAPTER_TITLE_MS,
) {
    companion object {
        val BUILT_IN_PRESETS: List<ReadingPreset> = listOf(
            ReadingPreset(
                id = "builtin_fluid",
                name = "Fluido",
                isBuiltIn = true,
                speechRate = 1.0f,
                pauseClauseMs = 120L,
                pauseSentenceMs = 200L,
                pauseExclamationQuestionMs = 280L,
                pauseDialogueTurnMs = 300L,
                pauseEllipsisMs = 420L,
                pauseParagraphMs = 300L,
                pauseChapterTitleMs = 700L,
            ),
            ReadingPreset(
                id = "builtin_narrative",
                name = "Narrativo",
                isBuiltIn = true,
                speechRate = 1.0f,
                pauseClauseMs = 220L,
                pauseSentenceMs = 350L,
                pauseExclamationQuestionMs = 480L,
                pauseDialogueTurnMs = 500L,
                pauseEllipsisMs = 650L,
                pauseParagraphMs = 600L,
                pauseChapterTitleMs = 1000L,
            ),
            ReadingPreset(
                id = "builtin_continuous",
                name = "Continuo",
                isBuiltIn = true,
                speechRate = 1.10f,
                pauseClauseMs = 40L,
                pauseSentenceMs = 80L,
                pauseExclamationQuestionMs = 120L,
                pauseDialogueTurnMs = 120L,
                pauseEllipsisMs = 180L,
                pauseParagraphMs = 100L,
                pauseChapterTitleMs = 400L,
            ),
        )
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
    val pauseClauseMs: Long = DEFAULT_PAUSE_CLAUSE_MS,
    val pauseSentenceMs: Long = DEFAULT_PAUSE_SENTENCE_MS,
    val pauseExclamationQuestionMs: Long = DEFAULT_PAUSE_EXCLAMATION_QUESTION_MS,
    val pauseDialogueTurnMs: Long = DEFAULT_PAUSE_DIALOGUE_TURN_MS,
    val pauseEllipsisMs: Long = DEFAULT_PAUSE_ELLIPSIS_MS,
    val pauseParagraphMs: Long = DEFAULT_PAUSE_PARAGRAPH_MS,
    val pauseChapterTitleMs: Long = DEFAULT_PAUSE_CHAPTER_TITLE_MS,
    val activePresetId: String? = "builtin_fluid",
    val customPresets: List<ReadingPreset> = emptyList(),
    val pcmStreamingEnabled: Boolean = false,
) {
    companion object {
        const val DEFAULT_VOICE_ID = "if_sara"
        const val DEFAULT_SPEECH_RATE = 1.0f
        const val DEFAULT_FONT_SIZE_SP = 18f
        const val DEFAULT_LINE_HEIGHT = 1.55f

        const val DEFAULT_PAUSE_CLAUSE_MS = 120L
        const val DEFAULT_PAUSE_SENTENCE_MS = 200L
        const val DEFAULT_PAUSE_EXCLAMATION_QUESTION_MS = 280L
        const val DEFAULT_PAUSE_DIALOGUE_TURN_MS = 300L
        const val DEFAULT_PAUSE_ELLIPSIS_MS = 420L
        const val DEFAULT_PAUSE_PARAGRAPH_MS = 300L
        const val DEFAULT_PAUSE_CHAPTER_TITLE_MS = 700L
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

        val PAUSE_CLAUSE_MS = longPreferencesKey("pause_clause_ms")
        val PAUSE_SENTENCE_MS = longPreferencesKey("pause_sentence_ms")
        val PAUSE_EXCL_QUEST_MS = longPreferencesKey("pause_excl_quest_ms")
        val PAUSE_DIALOGUE_MS = longPreferencesKey("pause_dialogue_ms")
        val PAUSE_ELLIPSIS_MS = longPreferencesKey("pause_ellipsis_ms")
        val PAUSE_PARAGRAPH_MS = longPreferencesKey("pause_paragraph_ms")
        val PAUSE_CHAPTER_TITLE_MS = longPreferencesKey("pause_chapter_title_ms")
        val ACTIVE_PRESET_ID = stringPreferencesKey("active_preset_id")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")
        val PCM_STREAMING_ENABLED = booleanPreferencesKey("pcm_streaming_enabled")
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
            pauseClauseMs = (prefs[Keys.PAUSE_CLAUSE_MS] ?: PlayerPreferences.DEFAULT_PAUSE_CLAUSE_MS)
                .coerceIn(0L, 800L),
            pauseSentenceMs = (prefs[Keys.PAUSE_SENTENCE_MS] ?: PlayerPreferences.DEFAULT_PAUSE_SENTENCE_MS)
                .coerceIn(0L, 1000L),
            pauseExclamationQuestionMs = (prefs[Keys.PAUSE_EXCL_QUEST_MS]
                ?: PlayerPreferences.DEFAULT_PAUSE_EXCLAMATION_QUESTION_MS).coerceIn(0L, 1200L),
            pauseDialogueTurnMs = (prefs[Keys.PAUSE_DIALOGUE_MS]
                ?: PlayerPreferences.DEFAULT_PAUSE_DIALOGUE_TURN_MS).coerceIn(0L, 1200L),
            pauseEllipsisMs = (prefs[Keys.PAUSE_ELLIPSIS_MS]
                ?: PlayerPreferences.DEFAULT_PAUSE_ELLIPSIS_MS).coerceIn(0L, 1500L),
            pauseParagraphMs = (prefs[Keys.PAUSE_PARAGRAPH_MS]
                ?: PlayerPreferences.DEFAULT_PAUSE_PARAGRAPH_MS).coerceIn(0L, 1500L),
            pauseChapterTitleMs = (prefs[Keys.PAUSE_CHAPTER_TITLE_MS]
                ?: PlayerPreferences.DEFAULT_PAUSE_CHAPTER_TITLE_MS).coerceIn(0L, 2000L),
            activePresetId = if (prefs.asMap().isEmpty()) "builtin_fluid" else prefs[Keys.ACTIVE_PRESET_ID],
            customPresets = decodePresets(prefs[Keys.CUSTOM_PRESETS_JSON]),
            pcmStreamingEnabled = prefs[Keys.PCM_STREAMING_ENABLED] ?: false,
        )
    }

    suspend fun setVoiceId(voiceId: String) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.VOICE_ID] = voiceId
            prefs.remove(Keys.ACTIVE_PRESET_ID)
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 2.0f)
            prefs.remove(Keys.ACTIVE_PRESET_ID)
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
            prefs.remove(Keys.ACTIVE_PRESET_ID)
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

    suspend fun setPcmStreamingEnabled(enabled: Boolean) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.PCM_STREAMING_ENABLED] = enabled
        }
    }

    suspend fun updatePauseSettings(
        clauseMs: Long? = null,
        sentenceMs: Long? = null,
        exclamationQuestionMs: Long? = null,
        dialogueTurnMs: Long? = null,
        ellipsisMs: Long? = null,
        paragraphMs: Long? = null,
        chapterTitleMs: Long? = null,
    ) {
        context.playerPreferencesDataStore.edit { prefs ->
            clauseMs?.let { prefs[Keys.PAUSE_CLAUSE_MS] = it.coerceIn(0L, 800L) }
            sentenceMs?.let { prefs[Keys.PAUSE_SENTENCE_MS] = it.coerceIn(0L, 1000L) }
            exclamationQuestionMs?.let { prefs[Keys.PAUSE_EXCL_QUEST_MS] = it.coerceIn(0L, 1200L) }
            dialogueTurnMs?.let { prefs[Keys.PAUSE_DIALOGUE_MS] = it.coerceIn(0L, 1200L) }
            ellipsisMs?.let { prefs[Keys.PAUSE_ELLIPSIS_MS] = it.coerceIn(0L, 1500L) }
            paragraphMs?.let { prefs[Keys.PAUSE_PARAGRAPH_MS] = it.coerceIn(0L, 1500L) }
            chapterTitleMs?.let { prefs[Keys.PAUSE_CHAPTER_TITLE_MS] = it.coerceIn(0L, 2000L) }
            prefs.remove(Keys.ACTIVE_PRESET_ID)
        }
    }

    suspend fun applyPreset(preset: ReadingPreset) {
        context.playerPreferencesDataStore.edit { prefs ->
            prefs[Keys.VOICE_ID] = preset.voiceId
            prefs[Keys.SPEECH_RATE] = preset.speechRate.coerceIn(0.75f, 2.0f)
            prefs[Keys.DUAL_VOICE] = preset.dualVoiceEnabled
            prefs[Keys.PAUSE_CLAUSE_MS] = preset.pauseClauseMs.coerceIn(0L, 800L)
            prefs[Keys.PAUSE_SENTENCE_MS] = preset.pauseSentenceMs.coerceIn(0L, 1000L)
            prefs[Keys.PAUSE_EXCL_QUEST_MS] = preset.pauseExclamationQuestionMs.coerceIn(0L, 1200L)
            prefs[Keys.PAUSE_DIALOGUE_MS] = preset.pauseDialogueTurnMs.coerceIn(0L, 1200L)
            prefs[Keys.PAUSE_ELLIPSIS_MS] = preset.pauseEllipsisMs.coerceIn(0L, 1500L)
            prefs[Keys.PAUSE_PARAGRAPH_MS] = preset.pauseParagraphMs.coerceIn(0L, 1500L)
            prefs[Keys.PAUSE_CHAPTER_TITLE_MS] = preset.pauseChapterTitleMs.coerceIn(0L, 2000L)
            prefs[Keys.ACTIVE_PRESET_ID] = preset.id
        }
    }

    suspend fun saveCustomPreset(name: String, current: PlayerPreferences): ReadingPreset {
        val cleanName = name.trim().ifEmpty { "Preset personalizzato" }
        val newPreset = ReadingPreset(
            id = "custom_${UUID.randomUUID()}",
            name = cleanName,
            isBuiltIn = false,
            voiceId = current.voiceId,
            speechRate = current.speechRate,
            dualVoiceEnabled = current.dualVoiceEnabled,
            pauseClauseMs = current.pauseClauseMs,
            pauseSentenceMs = current.pauseSentenceMs,
            pauseExclamationQuestionMs = current.pauseExclamationQuestionMs,
            pauseDialogueTurnMs = current.pauseDialogueTurnMs,
            pauseEllipsisMs = current.pauseEllipsisMs,
            pauseParagraphMs = current.pauseParagraphMs,
            pauseChapterTitleMs = current.pauseChapterTitleMs,
        )
        context.playerPreferencesDataStore.edit { prefs ->
            val existing = decodePresets(prefs[Keys.CUSTOM_PRESETS_JSON])
            val updated = existing + newPreset
            prefs[Keys.CUSTOM_PRESETS_JSON] = encodePresets(updated)
            prefs[Keys.ACTIVE_PRESET_ID] = newPreset.id
        }
        return newPreset
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.playerPreferencesDataStore.edit { prefs ->
            val existing = decodePresets(prefs[Keys.CUSTOM_PRESETS_JSON])
            val updated = existing.filterNot { it.id == presetId }
            prefs[Keys.CUSTOM_PRESETS_JSON] = encodePresets(updated)
            if (prefs[Keys.ACTIVE_PRESET_ID] == presetId) {
                prefs.remove(Keys.ACTIVE_PRESET_ID)
            }
        }
    }

    private fun encodePresets(presets: List<ReadingPreset>): String {
        val arr = JSONArray()
        for (p in presets) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("voiceId", p.voiceId)
                    put("speechRate", p.speechRate.toDouble())
                    put("dualVoiceEnabled", p.dualVoiceEnabled)
                    put("pauseClauseMs", p.pauseClauseMs)
                    put("pauseSentenceMs", p.pauseSentenceMs)
                    put("pauseExclamationQuestionMs", p.pauseExclamationQuestionMs)
                    put("pauseDialogueTurnMs", p.pauseDialogueTurnMs)
                    put("pauseEllipsisMs", p.pauseEllipsisMs)
                    put("pauseParagraphMs", p.pauseParagraphMs)
                    put("pauseChapterTitleMs", p.pauseChapterTitleMs)
                },
            )
        }
        return arr.toString()
    }

    private fun decodePresets(rawJson: String?): List<ReadingPreset> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    add(
                        ReadingPreset(
                            id = id,
                            name = name,
                            isBuiltIn = false,
                            voiceId = obj.optString("voiceId", PlayerPreferences.DEFAULT_VOICE_ID),
                            speechRate = obj.optDouble("speechRate", PlayerPreferences.DEFAULT_SPEECH_RATE.toDouble())
                                .toFloat().coerceIn(0.75f, 2.0f),
                            dualVoiceEnabled = obj.optBoolean("dualVoiceEnabled", false),
                            pauseClauseMs = obj.optLong("pauseClauseMs", PlayerPreferences.DEFAULT_PAUSE_CLAUSE_MS)
                                .coerceIn(0L, 800L),
                            pauseSentenceMs = obj.optLong("pauseSentenceMs", PlayerPreferences.DEFAULT_PAUSE_SENTENCE_MS)
                                .coerceIn(0L, 1000L),
                            pauseExclamationQuestionMs = obj.optLong(
                                "pauseExclamationQuestionMs",
                                PlayerPreferences.DEFAULT_PAUSE_EXCLAMATION_QUESTION_MS,
                            ).coerceIn(0L, 1200L),
                            pauseDialogueTurnMs = obj.optLong(
                                "pauseDialogueTurnMs",
                                PlayerPreferences.DEFAULT_PAUSE_DIALOGUE_TURN_MS,
                            ).coerceIn(0L, 1200L),
                            pauseEllipsisMs = obj.optLong(
                                "pauseEllipsisMs",
                                PlayerPreferences.DEFAULT_PAUSE_ELLIPSIS_MS,
                            ).coerceIn(0L, 1500L),
                            pauseParagraphMs = obj.optLong(
                                "pauseParagraphMs",
                                PlayerPreferences.DEFAULT_PAUSE_PARAGRAPH_MS,
                            ).coerceIn(0L, 1500L),
                            pauseChapterTitleMs = obj.optLong(
                                "pauseChapterTitleMs",
                                PlayerPreferences.DEFAULT_PAUSE_CHAPTER_TITLE_MS,
                            ).coerceIn(0L, 2000L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
