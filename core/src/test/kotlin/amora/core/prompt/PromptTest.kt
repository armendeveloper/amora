package amora.core.prompt

import amora.core.model.ChatMessage
import amora.core.model.Memory
import amora.core.model.Personality
import amora.core.model.Role
import amora.core.model.Settings
import amora.core.text.Mood
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PromptTest {

    private val now = ZonedDateTime.of(2026, 11, 30, 21, 15, 0, 0, ZoneId.of("Asia/Yerevan"))

    @Test
    fun persona_namesHerAndOwner() {
        val p = PromptBuilder.persona(Settings(herName = "Ani", userName = "Armen"))
        assertContains(p, "Ani")
        assertContains(p, "Armen")
    }

    @Test
    fun persona_asksNameWhenUnknown() {
        val p = PromptBuilder.persona(Settings(userName = ""))
        assertContains(p, "ask their name")
    }

    @Test
    fun persona_followsPreset() {
        assertContains(PromptBuilder.persona(Settings(personality = Personality.PLAYFUL)), "playful")
        val custom = PromptBuilder.persona(Settings(personality = Personality.CUSTOM, customPersonality = "Loves astronomy and puns."))
        assertContains(custom, "Loves astronomy and puns.")
    }

    @Test
    fun persona_hasWellbeingRules() {
        val p = PromptBuilder.persona(Settings())
        assertContains(p, "if they sincerely ask")
        assertContains(p, "friends")
    }

    @Test
    fun context_listsMemoriesWithIds() {
        val c = PromptBuilder.context(Settings(), listOf(Memory("m1", "Works as a teacher", 0)), now, spokenTurn = false)
        assertContains(c, "[m1] Works as a teacher")
        assertContains(c, "save_memory")
        assertContains(c, "forget_memory")
    }

    @Test
    fun context_armenianVoice() {
        assertContains(PromptBuilder.context(Settings(voiceLanguage = "hy-AM"), emptyList(), now, spokenTurn = true), "Armenian")
    }

    @Test
    fun context_spokenTurnAsksForShortSpokenReply() {
        assertContains(PromptBuilder.context(Settings(), emptyList(), now, spokenTurn = true), "spoken aloud")
        assertContains(PromptBuilder.context(Settings(), emptyList(), now, spokenTurn = false), "texting")
    }

    @Test
    fun context_includesLocalTime() {
        assertContains(PromptBuilder.context(Settings(), emptyList(), now, spokenTurn = false), "21:15")
    }

    @Test
    fun context_asksForMoodTag() {
        val c = PromptBuilder.context(Settings(), emptyList(), now, spokenTurn = false)
        assertContains(c, "[mood:")
        Mood.entries.forEach { assertContains(c, it.name.lowercase()) }
    }

    private fun m(id: String, role: Role, text: String = id, error: Boolean = false) = ChatMessage(id, role, text, 0, error)

    @Test
    fun history_dropsErrorsAndStartsWithUser() {
        val all = listOf(m("g", Role.HER), m("a", Role.USER), m("b", Role.HER, error = true), m("c", Role.HER), m("d", Role.USER))
        assertEquals(listOf("a", "c", "d"), HistoryWindow.select(all).map { it.text })
    }

    @Test
    fun history_mergesSameRoleRuns() {
        val out = HistoryWindow.select(listOf(m("1", Role.USER, "a"), m("2", Role.USER, "b")))
        assertEquals(1, out.size)
        assertEquals("a\nb", out.single().text)
    }

    @Test
    fun history_keepsLastMax() {
        val all = (1..100).map { m("$it", if (it % 2 == 1) Role.USER else Role.HER) }
        val out = HistoryWindow.select(all + m("last", Role.USER))
        assertTrue(out.size <= 40)
        assertEquals("last", out.last().text)
        assertEquals(Role.USER, out.first().role)
    }

    /** A conversation of [turns] full turns plus the owner's new message. */
    private fun chatOf(turns: Int) =
        (1..turns).flatMap { listOf(m("u$it", Role.USER), m("h$it", Role.HER)) } + m("new", Role.USER)

    @Test
    fun history_windowStartStaysPutForSeveralTurns() {
        // Each turn adds 2 messages. The window's first message (the start of the cached
        // prefix) must not move on every turn, only every few turns.
        val starts = (20..40).map { HistoryWindow.select(chatOf(it)).first().text }
        val moves = starts.zipWithNext().count { (a, b) -> a != b }
        assertTrue(moves <= 3, "window start moved $moves times in 20 turns: $starts")
        (20..40).forEach { assertTrue(HistoryWindow.select(chatOf(it)).size <= 40) }
    }
}
