package com.mediamanager.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RandomTimesTest {

    @Test
    fun everyResultRespectsGapAndWindow() {
        val random = Random(42)
        repeat(10_000) {
            val start = random.nextInt(0, 600)
            val end = start + random.nextInt(0, 800)
            val count = random.nextInt(1, 8)
            val gap = random.nextInt(0, 200)
            val times = RandomTimes.pickTimes(start, end, count, gap, random)
            assertTrue(times.size <= count)
            assertTrue(times.all { it in start..end })
            times.zipWithNext().forEach { (a, b) -> assertTrue("gap violated: $a $b gap=$gap", b - a >= gap) }
        }
    }

    @Test
    fun countThatDoesNotFitReturnsFewer() {
        // 09:00–10:00 with a 30-minute gap fits at most 3 posts.
        val times = RandomTimes.pickTimes(540, 600, 5, 30, Random(1))
        assertEquals(3, times.size)
    }

    @Test
    fun zeroLengthWindowReturnsOneAtMost() {
        assertEquals(listOf(600), RandomTimes.pickTimes(600, 600, 3, 30, Random(1)))
        assertEquals(emptyList<Int>(), RandomTimes.pickTimes(600, 590, 3, 30, Random(1)))
    }
}
