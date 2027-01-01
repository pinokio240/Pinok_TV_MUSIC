package com.pinok.tvmusic.data

/**
 * Пресеты эквалайзера — порт `EqualizerPreset` из PinoK_1 (VKnext vmp:
 * 18 пресетов, 9 полос 60Hz..14kHz в dB с шагом 0.5).
 */
data class EqualizerPreset(
    val name: String,
    val bands: List<Float>,
) {
    companion object {
        val DEFAULT = EqualizerPreset("По умолчанию", List(9) { 0f })
        val CLASSICAL = EqualizerPreset("Классика", listOf(-0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -3.5f, -3.5f, -3.5f, -4.5f))
        val CLUB = EqualizerPreset("Клуб", listOf(-0.5f, 4f, 2.5f, 2.5f, 2.5f, 1.5f, -0.5f, -0.5f, -0.5f))
        val DANCE = EqualizerPreset("Танцевальная", listOf(3.5f, 1f, -0.5f, -0.5f, -2.5f, -3.5f, -3.5f, -0.5f, -0.5f))
        val BASS_BOOST = EqualizerPreset("Басы", listOf(4.5f, 4.5f, 2.5f, 0.5f, -2f, -4f, -5f, -5.5f, -5.5f))
        val BASS_AND_TREBLE = EqualizerPreset("Басы и высокие", listOf(2.5f, -0.5f, -3.5f, -2f, 0.5f, 4f, 5.5f, 6f, 6f))
        val TREBLE = EqualizerPreset("Высокие", listOf(-4.5f, -4.5f, -2f, 1f, 5.5f, 8f, 8f, 8f, 8f))
        val SPEAKERS = EqualizerPreset("Колонки", listOf(5.5f, 2.5f, -1.5f, -1f, 0.5f, 2f, 4.5f, 6f, 7f))
        val LARGE_HALL = EqualizerPreset("Большой зал", listOf(5f, 2.5f, 2.5f, -0.5f, -2f, -2f, -2f, -0.5f, -0.5f))
        val CONCERT = EqualizerPreset("Концерт", listOf(-0.5f, 2f, 2.5f, 2.5f, 2.5f, 2f, 1f, 1f, 1f))
        val PARTY = EqualizerPreset("Вечеринка", listOf(3.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 3.5f, 3.5f))
        val POP = EqualizerPreset("Поп", listOf(2f, 3.5f, 4f, 2.5f, -0.5f, -1f, -1f, -0.5f, -0.5f))
        val REGGAE = EqualizerPreset("Регги", listOf(-0.5f, -0.5f, -2.5f, -0.5f, 3f, 3f, -0.5f, -0.5f, -0.5f))
        val ROCK = EqualizerPreset("Рок", listOf(2f, -2.5f, -4f, -1.5f, 2f, 4f, 5.5f, 5.5f, 5.5f))
        val SKA = EqualizerPreset("Ска", listOf(-2f, -2f, -0.5f, 2f, 2.5f, 4f, 4.5f, 5.5f, 4.5f))
        val SOFT = EqualizerPreset("Мягкая", listOf(0.5f, -0.5f, -1f, -0.5f, 2f, 4f, 4.5f, 5.5f, 6f))
        val SOFT_ROCK = EqualizerPreset("Софт-рок", listOf(2f, 1f, -0.5f, -2f, -2.5f, -1.5f, -0.5f, 1f, 4f))
        val TECHNO = EqualizerPreset("Техно", listOf(2.5f, -0.5f, -2.5f, -2f, -0.5f, 4f, 4.5f, 4.5f, 4f))

        val ALL = listOf(
            DEFAULT, CLASSICAL, CLUB, DANCE, BASS_BOOST, BASS_AND_TREBLE, TREBLE,
            SPEAKERS, LARGE_HALL, CONCERT, PARTY, POP, REGGAE, ROCK, SKA, SOFT,
            SOFT_ROCK, TECHNO,
        )

        val FREQUENCY_LABELS = listOf(
            "60Hz", "170Hz", "310Hz", "600Hz", "1kHz", "3kHz", "6kHz", "12kHz", "14kHz",
        )
    }
}
