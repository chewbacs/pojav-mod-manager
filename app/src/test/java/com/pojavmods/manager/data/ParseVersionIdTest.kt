package com.pojavmods.manager.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ParseVersionIdTest {
    private fun check(id: String, mc: String?, loader: Loader?) =
        assertEquals(id, mc to loader, GameFolder.parseVersionId(id))

    @Test fun fabric() = check("fabric-loader-0.15.11-1.20.1", "1.20.1", Loader.FABRIC)
    @Test fun quilt() = check("quilt-loader-0.26.0-1.20.4", "1.20.4", Loader.QUILT)
    @Test fun forge() = check("1.20.1-forge-47.3.0", "1.20.1", Loader.FORGE)
    @Test fun neoforge() = check("neoforge-21.1.77", "1.21.1", Loader.NEOFORGE)
    @Test fun neoforgeMinorZero() = check("neoforge-21.0.167", "1.21", Loader.NEOFORGE)
    @Test fun vanilla() = check("1.21.4", "1.21.4", null)
    @Test fun optifine() = check("1.20.1-OptiFine_HD_U_I6", "1.20.1", null)
}

class VersionCompareTest {
    @Test fun newer() = assert(AppUpdater.compare("0.10.0", "0.9.1") > 0)
    @Test fun same() = assertEquals(0, AppUpdater.compare("0.2.0", "0.2"))
    @Test fun older() = assert(AppUpdater.compare("0.1.9", "0.2.0") < 0)
}
