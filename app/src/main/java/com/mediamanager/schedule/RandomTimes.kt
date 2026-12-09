package com.mediamanager.schedule

import kotlin.random.Random

object RandomTimes {
    /**
     * Picks up to [count] random minutes in [start, end] at least [minGap] apart, sorted.
     * Method: shrink the window by the total gap needed, pick random points in the shrunk window, sort them,
     * then add back one gap per earlier point. Every result respects the gap; if [count] doesn't fit,
     * as many as fit are returned.
     */
    fun pickTimes(start: Int, end: Int, count: Int, minGap: Int, random: Random): List<Int> {
        if (count <= 0 || end < start) return emptyList()
        val span = end - start
        val fit = if (minGap <= 0) count else minOf(count, span / minGap + 1)
        if (fit <= 0) return emptyList()
        val free = span - (fit - 1) * minGap.coerceAtLeast(0)
        return List(fit) { random.nextInt(free + 1) }
            .sorted()
            .mapIndexed { i, p -> start + p + i * minGap.coerceAtLeast(0) }
    }
}
