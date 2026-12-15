package com.arwen.core.tts

enum class ItalianVoice(
    val id: String,
    val speakerId: Int,
    val displayName: String,
    val description: String,
) {
    SARA(
        id = "if_sara",
        speakerId = 35,
        displayName = "Sara",
        description = "Voce femminile italiana naturale",
    ),
    NICOLA(
        id = "im_nicola",
        speakerId = 36,
        displayName = "Nicola",
        description = "Voce maschile italiana naturale",
    );

    fun opposite(): ItalianVoice = if (this == SARA) NICOLA else SARA

    companion object {
        fun fromId(id: String?): ItalianVoice =
            entries.firstOrNull { it.id == id } ?: SARA
    }
}
