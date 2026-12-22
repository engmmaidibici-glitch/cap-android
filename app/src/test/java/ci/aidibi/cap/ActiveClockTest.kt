package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveClockTest {
    private val S = 1000L

    @Test fun nothingDoneCountsNothing() {
        assertEquals(0, ActiveClock().seconds(500 * S))
    }

    @Test fun tapsThirtySecondsApartCountFully() {
        val c = ActiveClock()
        for (t in listOf(0L, 30L, 60L, 90L)) c.tap(t * S)
        assertEquals(90, c.seconds(90 * S))
        assertEquals(120, c.seconds(120 * S))
        assertEquals(150, c.seconds(400 * S))
    }

    @Test fun aTapThenFiveMinutesOfNothingCountsOneMinute() {
        val c = ActiveClock()
        c.tap(0)
        assertEquals(20, c.seconds(20 * S))
        assertEquals(60, c.seconds(300 * S))
    }

    @Test fun separateTapsAddUp() {
        val c = ActiveClock()
        c.tap(0)
        c.tap(500 * S)
        assertEquals(120, c.seconds(1000 * S))
    }

    @Test fun audioTimeCounts() {
        val c = ActiveClock()
        c.startAudio(0)
        assertEquals(200, c.seconds(200 * S)) // still recording after more than a minute
        c.stopAudio(200 * S)
        assertEquals(230, c.seconds(230 * S))
        assertEquals(260, c.seconds(900 * S)) // a minute after the sound ended
    }

    @Test fun overlapIsNotCountedTwice() {
        val c = ActiveClock()
        c.tap(0)
        c.tap(10 * S)
        c.startAudio(20 * S)
        c.stopAudio(50 * S)
        c.tap(70 * S)
        assertEquals(130, c.seconds(1000 * S)) // one span from 0 to 70 + 60
    }

    @Test fun recordingWhilePlayingCountsOnce() {
        val c = ActiveClock()
        c.startAudio(0)
        c.startAudio(5 * S)
        c.stopAudio(10 * S)
        assertEquals(100, c.seconds(100 * S)) // one sound still runs
        c.stopAudio(100 * S)
        assertEquals(160, c.seconds(1000 * S))
    }

    @Test fun anUnmatchedStopIsATap() {
        val c = ActiveClock()
        c.stopAudio(0)
        assertEquals(60, c.seconds(1000 * S))
    }
}
