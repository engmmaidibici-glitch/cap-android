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
    @Test fun aMissedCardComesBeforeOlderStrongerOnes() {
        val cards = listOf(Card("old3", 3, d.minusDays(5)), Card("old2", 2, d.minusDays(9)), Card("missed", 1, d), Card("later", 1, d.plusDays(1)))
        assertEquals(listOf("missed", "old2", "old3"), Srs.dueToday(cards, d).map { it.chunkId })
    }
    @Test fun withinABoxTheLongestOverdueFirst() {
        val cards = listOf(Card("a", 1, d), Card("b", 1, d.minusDays(3)), Card("c", 1, d.minusDays(1)))
        assertEquals(listOf("b", "c", "a"), Srs.dueToday(cards, d).map { it.chunkId })
    }
    @Test fun theSeventhNewCardOfADayIsDueTomorrow() {
        val cards = ArrayList<Card>()
        repeat(7) { cards += Srs.fresh("n$it", Srs.freshDue(cards, d)) }
        assertEquals(List(6) { d } + d.plusDays(1), cards.map { it.due })
    }
    @Test fun freshDueSkipsFullDaysAndCountsOnlyBoxOne() {
        val full = (0 until 6).map { Card("t$it", 1, d) } + (0 until 6).map { Card("m$it", 1, d.plusDays(1)) }
        assertEquals(d.plusDays(2), Srs.freshDue(full, d))
        val strong = (0 until 9).map { Card("s$it", 3, d) }
        assertEquals(d, Srs.freshDue(strong, d))
        assertEquals(d, Srs.freshDue(emptyList(), d))
    }
    @Test fun strengthBars() { assertEquals(1, Srs.strength(Card("x", 1, d))); assertEquals(2, Srs.strength(Card("x", 3, d))); assertEquals(3, Srs.strength(Card("x", 5, d))) }
}
