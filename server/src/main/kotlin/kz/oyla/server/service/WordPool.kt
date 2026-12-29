package kz.oyla.server.service

/** One spelling word: [word] in lower case, the taught [letter] (Ь, Ъ, Е or Ё) and its 0-based [index] in the word. */
data class SpellingWord(val word: String, val letter: String, val index: Int) {
    val upperWord: String get() = word.uppercase()
    fun contains(other: String): Boolean = other in upperWord
}

/**
 * Words of the letter and syllable games (docs/game-generation-contract.md, section 6): spelling words from the
 * specialists' sheets and words made only of open syllables, so every syllable boundary is certain.
 */
object WordPool {
    const val SoftSign = "Ь"
    const val HardSign = "Ъ"
    const val Ye = "Е"
    const val Yo = "Ё"

    /** The letters INSERT_LETTER and SORT_LETTERS teach, in display order. */
    val Letters: List<String> = listOf(SoftSign, HardSign, Ye, Yo)

    /** A word sits under one letter only, the one the sheet teaches with it. */
    val Spelling: List<SpellingWord> = listOf(
        w("объезд", HardSign, 2), w("подъезд", HardSign, 3), w("объём", HardSign, 2), w("съёмка", HardSign, 1),
        w("объявление", HardSign, 2), w("подъём", HardSign, 3), w("съезд", HardSign, 1), w("объятие", HardSign, 2),
        w("семья", SoftSign, 3), w("вьюга", SoftSign, 1), w("пьёт", SoftSign, 1), w("друзья", SoftSign, 4), w("ручьи", SoftSign, 3),
        w("соловьи", SoftSign, 5), w("письмо", SoftSign, 3), w("листья", SoftSign, 4), w("коньки", SoftSign, 3), w("бельё", SoftSign, 3),
        w("лёд", Yo, 1), w("мёд", Yo, 1), w("клён", Yo, 2), w("пёсик", Yo, 1), w("звёзды", Yo, 2), w("берёза", Yo, 3),
        w("самолёт", Yo, 5), w("орёл", Yo, 2), w("ребёнок", Yo, 3), w("телёнок", Yo, 3), w("рёбрышко", Yo, 1),
        w("медведь", Ye, 1), w("весна", Ye, 1), w("звезда", Ye, 2), w("лепесток", Ye, 1), w("сегодня", Ye, 1)
    )

    /** SPLIT_CHOICE and SPLIT_WORD: open syllables only (consonant + vowel), upper case. */
    val Splittable: List<String> = listOf(
        "МАМА", "РЫБА", "ЛУНА", "ПАПА", "ЛАПА", "ЛИСА", "ЛЕТО", "ЗИМА", "ВАЗА", "НОГА", "МУХА", "КАША",
        "РУКА", "ВОДА", "РОЗА", "КОЗА", "СОВА", "САНИ", "ПИЛА", "МЫЛО", "ГОРА", "ШУБА",
        "КОРОВА", "СОБАКА", "МАЛИНА", "БЕРЕГА", "МАШИНА", "ПАНАМА", "КОРОНА", "БЕРЁЗА", "РАКЕТА", "КУБИКИ", "СОРОКА", "ПОГОДА",
        "ВОРОНА", "МОЛОКО", "ГОЛОВА", "ЛОПАТА", "ДОРОГА",
        "ПИРАМИДА", "ЧЕРЕПАХА", "КУКУРУЗА", "ГУСЕНИЦА", "БАЛЕРИНА", "ПОМИДОРЫ"
    )

    fun spelling(letter: String): List<SpellingWord> = Spelling.filter { it.letter == letter }
    fun find(word: String): SpellingWord? = Spelling.firstOrNull { it.upperWord == word }

    /**
     * Russian words (Е and Ё written alike) that are real words with Е and with Ё: звезды — звёзды, небо — нёбо.
     * Asking «Е или Ё?» about them has no single answer.
     */
    private val DoubleReadings = setOf(
        "ЗВЕЗДЫ", "НЕБО", "ВСЕ", "ОСЕЛ", "МЕЛ", "СЕЛ", "ВЕСНЫ", "СЕСТРЫ", "ОЗЕРА", "ВЕДРА", "СЛЕЗЫ", "ГНЕЗДА", "СТЕКЛА", "ВЕСЛА",
        "СЕЛА", "БЕРЕГ", "БЕРЕТ", "УЗНАЕТ", "ПАДЕЖ", "ЖЕНЫ", "ПЧЕЛЫ", "ЩЕКИ", "ЗЕРНА", "МЕТЛЫ"
    )

    fun isDoubleReading(word: String): Boolean = word.uppercase().replace('Ё', 'Е') in DoubleReadings

    private const val Vowels = "АОУЫЭЕЁИЮЯ"

    /**
     * Syllables of an upper-case [word] when every boundary is certain: at most one consonant between two vowels.
     * A cluster («ложка», «семья») can be divided in more than one way, so it is refused.
     */
    fun syllables(word: String): List<String> {
        val vowels = word.indices.filter { word[it] in Vowels }
        if (vowels.size < 2) throw GenerationException("В слове «${word.lowercase()}» меньше двух слогов: делить нечего")
        val starts = vowels.zipWithNext().map { (left, right) ->
            if (right - left > 2) throw GenerationException("В слове «${word.lowercase()}» рядом стоят согласные, и его можно разделить по-разному. Возьмите слово, где между гласными одна согласная")
            // A single Й closes its syllable («рай-он» or «ра-йон»): not certain either.
            if (right - left == 2 && word[left + 1] in "ЙЬЪ") throw GenerationException("Слово «${word.lowercase()}» можно разделить на слоги по-разному. Возьмите другое слово")
            left + 1
        }
        return (listOf(0) + starts + word.length).zipWithNext { from, to -> word.substring(from, to) }
    }

    private fun w(word: String, letter: String, index: Int) = SpellingWord(word, letter, index)
}
