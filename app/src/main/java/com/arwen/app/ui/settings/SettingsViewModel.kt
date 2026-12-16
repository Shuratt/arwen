package com.arwen.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arwen.core.database.preferences.PlayerPreferences
import com.arwen.core.database.preferences.PlayerPreferencesRepository
import com.arwen.core.database.preferences.ReadingPreset
import com.arwen.core.tts.ItalianVoice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: PlayerPreferencesRepository,
) : ViewModel() {

    val preferences: StateFlow<PlayerPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerPreferences(),
        )

    fun setVoice(voice: ItalianVoice) {
        viewModelScope.launch {
            preferencesRepository.setVoiceId(voice.id)
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch {
            preferencesRepository.setSpeechRate(rate)
        }
    }

    fun setDualVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDualVoiceEnabled(enabled)
        }
    }

    fun setPcmStreamingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPcmStreamingEnabled(enabled)
        }
    }

    fun updatePauseSettings(
        clauseMs: Long? = null,
        sentenceMs: Long? = null,
        exclamationQuestionMs: Long? = null,
        dialogueTurnMs: Long? = null,
        ellipsisMs: Long? = null,
        paragraphMs: Long? = null,
        chapterTitleMs: Long? = null,
    ) {
        viewModelScope.launch {
            preferencesRepository.updatePauseSettings(
                clauseMs = clauseMs,
                sentenceMs = sentenceMs,
                exclamationQuestionMs = exclamationQuestionMs,
                dialogueTurnMs = dialogueTurnMs,
                ellipsisMs = ellipsisMs,
                paragraphMs = paragraphMs,
                chapterTitleMs = chapterTitleMs,
            )
        }
    }

    fun applyPreset(preset: ReadingPreset) {
        viewModelScope.launch {
            preferencesRepository.applyPreset(preset)
        }
    }

    fun saveCustomPreset(name: String) {
        val current = preferences.value
        viewModelScope.launch {
            preferencesRepository.saveCustomPreset(name, current)
        }
    }

    fun deleteCustomPreset(presetId: String) {
        viewModelScope.launch {
            preferencesRepository.deleteCustomPreset(presetId)
        }
    }

    fun resetToDefault() {
        applyPreset(ReadingPreset.BUILT_IN_PRESETS.first())
    }
}
