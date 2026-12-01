package com.ghostlock.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** KMI names must match the `kernelsu.ko` asset names (ksud's `<kmi>_kernelsu.ko`). */
class KernelModulesTest {
    @Test
    fun mapsUnameReleaseToKmi() {
        assertEquals("android14-6.1", KernelModules.kmiFor("6.1.138-android14-11-g0c3d559bcd85-ab14529422"))
        assertEquals("android13-5.15", KernelModules.kmiFor("5.15.104-android13-8-g8a1b2c3d4e5f"))
        assertEquals("android12-5.10", KernelModules.kmiFor("5.10.198-android12-9-00001-gabcdef"))
        assertEquals("android15-6.6", KernelModules.kmiFor("6.6.30-android15-8-g1122334455"))
    }

    @Test
    fun rejectsReleasesWithoutAndroidTag() {
        assertNull(KernelModules.kmiFor("4.14.190-perf+"))
        assertNull(KernelModules.kmiFor(""))
    }
}
