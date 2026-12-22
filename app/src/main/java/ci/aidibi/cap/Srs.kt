package ci.aidibi.cap

import java.time.LocalDate

/** One chunk in the Leitner schedule: its box (1..5) and the day it comes up again. */
data class Card(val chunkId: String, val box: Int, val due: LocalDate)

/** Leitner spaced repetition: a right answer moves a card one box up, a wrong one sends it back to box 1. */
object Srs {
    /** Days to wait in boxes 1..5. */
    val INTERVALS = intArrayOf(1, 2, 4, 8, 16)

    /** A new card, due the same day. */
    fun fresh(chunkId: String, today: LocalDate) = Card(chunkId, 1, today)

    fun review(card: Card, correct: Boolean, today: LocalDate): Card {
        val box = if (correct) minOf(card.box + 1, INTERVALS.size) else 1
        return Card(card.chunkId, box, today.plusDays(INTERVALS[box - 1].toLong()))
    }

    /** New phrases that may enter the review on one day (R56). */
    const val NEW_PER_DAY = 6

    /**
     * The cards to review today, the weakest first (a card just missed, in box 1, before an older one in box 3),
     * then the longest overdue (R56).
     */
    fun dueToday(cards: List<Card>, today: LocalDate, limit: Int = 12): List<Card> =
        cards.filter { !it.due.isAfter(today) }.sortedWith(compareBy<Card>({ it.box }, { it.due })).take(limit)

    /**
     * When a new card is first due (R56): the first date from [today] on which fewer than [perDay] box-1 cards
     * are due, so that at most [perDay] new phrases reach the review in a day and the rest wait their turn.
     */
    fun freshDue(cards: List<Card>, today: LocalDate, perDay: Int = NEW_PER_DAY): LocalDate {
        val onDate = cards.filter { it.box == 1 }.groupingBy { it.due }.eachCount()
        val most = maxOf(1, perDay)
        var d = today
        while ((onDate[d] ?: 0) >= most) d = d.plusDays(1)
        return d
    }

    /** 1..3 bars: boxes 1-2, boxes 3-4, box 5. */
    fun strength(card: Card): Int = when {
        card.box <= 2 -> 1
        card.box <= 4 -> 2
        else -> 3
    }
}
