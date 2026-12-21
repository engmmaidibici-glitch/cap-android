package ci.aidibi.cap

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SrsTest {
    private val d = LocalDate.of(2026, 12, 21)
    @Test fun correctMovesUpAndWaits() { val c = Srs.review(Srs.fresh("x", d), true, d); assertEquals(2, c.box); assertEquals(d.plusDays(2), c.due) }
    @Test fun wrongGoesBackToBoxOneTomorrow() { val c = Srs.review(Card("x", 4, d), false, d); assertEquals(1, c.box); assertEquals(d.plusDays(1), c.due) }
    @Test fun topBoxStaysAtSixteen() { assertEquals(d.plusDays(16), Srs.review(Card("x", 5, d), true, d).due) }
    @Test fun dueTodayOldestFirstCappedAtTwelve() {
        val cards = (0 until 20).map { Card("c$it", 1, d.minusDays(it.toLong())) }
        assertEquals("c19", Srs.dueToday(cards, d).first().chunkId); assertEquals(12, Srs.dueToday(cards, d).size)
    }
    @Test fun strengthBars() { assertEquals(1, Srs.strength(Card("x", 1, d))); assertEquals(2, Srs.strength(Card("x", 3, d))); assertEquals(3, Srs.strength(Card("x", 5, d))) }
}
