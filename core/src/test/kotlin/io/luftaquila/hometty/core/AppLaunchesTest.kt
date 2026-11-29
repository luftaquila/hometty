package io.luftaquila.hometty.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLaunchesTest {
    @Test
    fun countReadsTheFieldAndTreatsBadValuesAsZero() {
        assertEquals(12, AppLaunches.count(mapOf("launches" to "12")))
        assertEquals(0, AppLaunches.count(mapOf("favorite" to "true")))
        assertEquals(0, AppLaunches.count(null))
        assertEquals(0, AppLaunches.count(mapOf("launches" to "many")))
        assertEquals(0, AppLaunches.count(mapOf("launches" to "-3")))
    }

    @Test
    fun mostLaunchedComesFirstAndTiesKeepNameOrder() {
        val apps = listOf("Maps" to 3, "Chrome" to 9, "Clock" to 3, "Atlas" to 0)
        assertEquals(
            listOf("Chrome", "Clock", "Maps", "Atlas"),
            AppLaunches.mostLaunched(apps, { it.second }, compareBy { it.first }).map { it.first },
        )
    }

    @Test
    fun tableAlignsCountsAndShares() {
        assertEquals(
            "150   50%  Chrome\n" + " 49   16%  Maps\n" + "  1   <1%  Clock",
            AppLaunches.table(listOf("Chrome" to 150, "Maps" to 49, "Clock" to 1), 300),
        )
    }

    @Test
    fun summaryReadsLikeShellOutput() {
        assertEquals("apps: 36\nlaunches: 207", AppLaunches.summary(207, 36))
    }

    @Test
    fun shareRoundsToWholePercents() {
        assertEquals("33%", AppLaunches.share(1, 3))
        assertEquals("100%", AppLaunches.share(5, 5))
        assertEquals("<1%", AppLaunches.share(1, 1000))
        assertEquals("0%", AppLaunches.share(0, 10))
        assertEquals("0%", AppLaunches.share(3, 0))
    }
}
