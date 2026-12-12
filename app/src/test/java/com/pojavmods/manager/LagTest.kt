package com.pojavmods.manager

import com.pojavmods.manager.data.GameLogs
import com.pojavmods.manager.data.InstalledMod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LagTest {
    private fun line(ms: Long) =
        "[10Oct2026 20:11:0${ms % 10}.000] [Server thread/WARN] [minecraft/MinecraftServer]: Can't keep up! Is the server overloaded? Running ${ms}ms or ${ms / 50} ticks behind"

    @Test fun repeatedCantKeepUpIsReported() {
        val lag = GameLogs.lag(listOf(line(2500), "otra cosa", line(28123), line(4000)).joinToString("\n"))!!
        assertEquals(3, lag.count)
        assertEquals(28123L, lag.maxMs)
        assertEquals(34623L, lag.totalMs)
        assertTrue(lag.heavy)
    }

    @Test fun onceIsNormal() {
        assertNull(GameLogs.lag(line(2100)))
        assertNull(GameLogs.lag("nada"))
    }

    @Test fun heaviestEnabledMods() {
        fun m(n: String, size: Long, on: Boolean = true) = InstalledMod("$n.jar", size, on, n, null)
        val list = GameLogs.heaviest(listOf(m("spawn", 83_000_000), m("boh", 88_000_000, on = false), m("jei", 1_000_000),
            m("create", 15_000_000), m("alexscaves", 75_000_000).copy(fromServer = true)), 2)
        assertEquals(listOf("spawn", "create"), list.map { it.name })
    }
}
