package com.pojavmods.manager

import com.pojavmods.manager.data.RestorePlan
import com.pojavmods.manager.data.RestorePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestorePlanTest {
    @Test fun updateIsUndoneByCopyingBackTheOldJarAndRemovingTheNewOne() {
        val p = RestorePlan.compute(
            before = listOf("create-0.5.1.j.jar", "jei.jar"),
            saved = setOf("create-0.5.1.j.jar"),
            current = listOf("create-6.0.8.jar", "jei.jar", "flywheel.jar"),
        )
        assertEquals(listOf("create-0.5.1.j.jar"), p.copyBack)
        assertEquals(listOf("create-6.0.8.jar", "flywheel.jar"), p.delete)
        assertTrue(p.rename.isEmpty())
        assertTrue(p.lost.isEmpty())
    }

    @Test fun togglesAreRenamedBackWithoutCopies() {
        val p = RestorePlan.compute(
            before = listOf("a.jar", "b.jar.disabled"),
            saved = emptySet(),
            current = listOf("a.jar.disabled", "b.jar"),
        )
        assertEquals(setOf("a.jar.disabled" to "a.jar", "b.jar" to "b.jar.disabled"), p.rename.toSet())
        assertTrue(p.delete.isEmpty() && p.copyBack.isEmpty() && p.lost.isEmpty())
    }

    @Test fun deletedDisabledModComesBackDisabled() {
        val p = RestorePlan.compute(listOf("x.jar.disabled", "y.jar"), setOf("x.jar.disabled"), listOf("y.jar"))
        assertEquals(listOf("x.jar.disabled"), p.copyBack)
        assertTrue(p.isEmpty.not())
    }

    @Test fun fileGoneWithoutCopyIsReportedLost() {
        val p = RestorePlan.compute(listOf("x.jar", "y.jar"), emptySet(), listOf("y.jar"))
        assertEquals(listOf("x.jar"), p.lost)
        assertTrue(p.isEmpty)
    }

    @Test fun noChangesMeansEmptyPlan() {
        assertTrue(RestorePlan.compute(listOf("a.jar"), emptySet(), listOf("a.jar")).isEmpty)
    }

    @Test fun pruneKeepsTheNewest() {
        val ids = listOf("2026-12-01_100000", "2026-12-03_100000", "2026-12-02_100000", "2026-12-03_100000_2")
        assertEquals(listOf("2026-12-02_100000", "2026-12-01_100000"), RestorePlan.prune(ids, 2))
    }

    @Test fun jsonRoundTrip() {
        val p = RestorePoint("id", "Actualizar Create", 123L, "change", listOf("a.jar"), listOf("a.jar"), mapOf("a.jar" to "MODRINTH:LNytGWDc"))
        assertEquals(p, RestorePoint.fromJson("id", p.toJson()))
    }
}
