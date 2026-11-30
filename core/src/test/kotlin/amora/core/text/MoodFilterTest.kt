package amora.core.text

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoodFilterTest {

    @Test
    fun stripsLeadingTagAcrossDeltas() {
        val f = MoodFilter()
        assertEquals("", f.feed("[mo"))
        assertEquals("Hi", f.feed("od:loving] Hi"))
        assertEquals(" there", f.feed(" there"))
        assertEquals(Mood.LOVING, f.mood)
    }

    @Test
    fun unknownMoodIsNeutral() {
        val f = MoodFilter()
        assertEquals("Hey", f.feed("[mood:grumpy]Hey"))
        assertEquals(Mood.NEUTRAL, f.mood)
    }

    @Test
    fun noTagPassesThroughImmediately() {
        val f = MoodFilter()
        assertEquals("Hel", f.feed("Hel"))
        assertEquals("lo there", f.feed("lo there"))
        assertNull(f.mood)
    }

    @Test
    fun bracketThatIsNotAMoodTagIsKept() {
        val f = MoodFilter()
        assertEquals("", f.feed("["))
        assertEquals("[laughs] ok", f.feed("laughs] ok"))
        assertNull(f.mood)
    }

    @Test
    fun unfinishedTagIsReleasedOnFlush() {
        val f = MoodFilter()
        assertEquals("", f.feed("[mo"))
        assertEquals("[mo", f.flush())
    }

    @Test
    fun tagAloneThenFlushGivesEmpty() {
        val f = MoodFilter()
        assertEquals("", f.feed("[mood:sad]"))
        assertEquals("", f.flush())
        assertEquals(Mood.SAD, f.mood)
    }

    @Test
    fun caseInsensitiveMood() {
        val f = MoodFilter()
        assertEquals("Yay", f.feed("[Mood: HAPPY] Yay"))
        assertEquals(Mood.HAPPY, f.mood)
    }
}
