package amora.core.text

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SentenceSplitterTest {

    @Test
    fun splitsOnTerminatorFollowedBySpace() {
        val s = SentenceSplitter()
        assertEquals(listOf("Hi there, love."), s.feed("Hi there, love. How are"))
        assertEquals(emptyList(), s.feed(" you?"))
        assertEquals("How are you?", s.flush())
        assertNull(s.flush())
    }

    @Test
    fun armenianFullStopEndsSentence() {
        val s = SentenceSplitter()
        assertEquals(
            listOf("Բարև, սիրելիս։", "Ինչպե՞ս ես այսօր։"),
            s.feed("Բարև, սիրելիս։ Ինչպե՞ս ես այսօր։ "),
        )
    }

    @Test
    fun colonAsFullStop() {
        val s = SentenceSplitter()
        assertEquals(listOf("Լավ եմ, շնորհակալ եմ:"), s.feed("Լավ եմ, շնորհակալ եմ: Իսկ դու՞ "))
    }

    @Test
    fun decimalAndEllipsisNotSplitMidway() {
        val s = SentenceSplitter()
        assertEquals(emptyList(), s.feed("It costs 3.5 dollars...ok"))
        assertEquals("It costs 3.5 dollars...ok", s.flush())
    }

    @Test
    fun terminatorAtEndOfDeltaWaitsForNextChar() {
        val s = SentenceSplitter()
        assertEquals(emptyList(), s.feed("That is wonderful news."))
        assertEquals(listOf("That is wonderful news."), s.feed(" Tell me"))
    }

    @Test
    fun shortFragmentsMerge() {
        val s = SentenceSplitter()
        assertEquals(listOf("Oh. Hey. I missed you so much!"), s.feed("Oh. Hey. I missed you so much! "))
    }

    @Test
    fun newlineEndsSentence() {
        val s = SentenceSplitter()
        assertEquals(listOf("First line here"), s.feed("First line here\nSecond"))
        assertEquals("Second", s.flush())
    }
}
