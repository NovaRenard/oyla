package kz.oyla.server.service

import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.GameExerciseConfig

/**
 * Standard child-facing instructions that depend on the generated variant: the level of a game may be changed in the
 * lesson, and the letter or the number of syllables may be drawn at random. A text a methodist wrote is never touched.
 */
object GameTexts {
    const val PhoneticsTwoColors = "Гласные раскрась красным, согласные — синим"
    const val PhoneticsThreeColors = "Гласные — красным, твёрдые — синим, мягкие — зелёным"
    const val FindWords = "Найди все слова с этой буквой"
    const val SayWord = "Придумай слово и скажи его вслух"

    /** [stored] made exact for the concrete variant [config], or [stored] itself when it is not a standard text. */
    fun instruction(type: ActivityType, stored: String, config: GameExerciseConfig): String = when {
        type == ActivityType.PHONETICS && (stored == PhoneticsTwoColors || stored == PhoneticsThreeColors) ->
            if (GameGenerator.Soft in config.groupLabels) PhoneticsThreeColors else PhoneticsTwoColors
        type == ActivityType.FIND_WORDS && stored == FindWords -> "Найди все слова с ${letter(config.sound)}"
        type == ActivityType.SAY_WORD && stored == SayWord -> "Придумай слово " + (config.sound?.let { "с ${letter(it)}" } ?: "из ${syllables(config.operandA)}")
        else -> stored
    }

    private fun letter(sound: String?) = when (sound) {
        WordPool.SoftSign -> "мягким знаком"
        WordPool.HardSign -> "твёрдым знаком"
        else -> "буквой «${sound.orEmpty()}»"
    }

    private fun syllables(count: Int?) = when (count) {
        1 -> "одного слога"
        2 -> "двух слогов"
        3 -> "трёх слогов"
        else -> "четырёх слогов"
    }
}
