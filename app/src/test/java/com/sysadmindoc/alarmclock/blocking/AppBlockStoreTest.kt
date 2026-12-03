package com.sysadmindoc.alarmclock.blocking

import org.junit.Assert.assertEquals
import org.junit.Test

class AppBlockStoreTest {
    private val minute = 60_000L

    @Test
    fun `same boot counts down by the elapsed clock`() {
        val left = AppBlockStore.remainingNow(
            storedRemaining = 30 * minute,
            storedElapsed = 1_000_000L,
            storedBootCount = 7,
            nowElapsed = 1_000_000L + 10 * minute,
            nowBootCount = 7
        )
        assertEquals(20 * minute, left)
    }

    @Test
    fun `a reboot resumes with the time that was left`() {
        val left = AppBlockStore.remainingNow(
            storedRemaining = 25 * minute,
            storedElapsed = 9_000_000L,
            storedBootCount = 7,
            nowElapsed = 40_000L,
            nowBootCount = 8
        )
        assertEquals(25 * minute, left)
    }

    @Test
    fun `an elapsed clock that went backwards is treated as a reboot`() {
        val left = AppBlockStore.remainingNow(
            storedRemaining = 25 * minute,
            storedElapsed = 9_000_000L,
            storedBootCount = -1,
            nowElapsed = 40_000L,
            nowBootCount = -1
        )
        assertEquals(25 * minute, left)
    }

    @Test
    fun `a finished block reads zero, never negative`() {
        val left = AppBlockStore.remainingNow(
            storedRemaining = 5 * minute,
            storedElapsed = 0L,
            storedBootCount = 3,
            nowElapsed = 60 * minute,
            nowBootCount = 3
        )
        assertEquals(0L, left)
    }

    @Test
    fun `no block can run past the four hour cap`() {
        val left = AppBlockStore.remainingNow(
            storedRemaining = 999 * minute,
            storedElapsed = 0L,
            storedBootCount = 3,
            nowElapsed = 0L,
            nowBootCount = 3
        )
        assertEquals(AppBlockStore.MAX_MINUTES * minute, left)
        assertEquals(AppBlockStore.MAX_MINUTES, AppBlockStore.clampMinutes(10_000))
        assertEquals(1, AppBlockStore.clampMinutes(0))
    }
}
