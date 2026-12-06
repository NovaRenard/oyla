package kz.oyla.app.ui.session

import org.junit.Assert.assertEquals
import org.junit.Test

/** The bundled recordings in res/raw were named by this rule; the keys below are real file names. */
class VoiceKeyTest {
    @Test
    fun matchesTheRecordingNames() {
        assertEquals("voice_33356aa8b3", voiceKey("Найди картинку, в названии которой есть звук «Р»"))
        assertEquals("voice_4abf216563", voiceKey("Запомни картинку и найди её"))
        assertEquals("voice_b5d16674fc", voiceKey("Поставь стрелки, чтобы Ойлик дошёл до конфеты, и нажми «Поехали»"))
        assertEquals("voice_fa127f8411", voiceKey("Молодец!"))
    }

    @Test
    fun ignoresCasePunctuationAndYo() {
        assertEquals(voiceKey("Запомни картинку и найди её"), voiceKey("  запомни картинку, и найди ЕЕ. "))
    }
}
