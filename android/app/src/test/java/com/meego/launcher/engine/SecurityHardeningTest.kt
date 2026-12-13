package com.meego.launcher.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityHardeningTest {

    @Test
    fun shizukuPackageValidatorAllowsNormalPackagesAndBlocksInjectionOrCriticalSystemApps() {
        assertTrue(ShizukuBridge.isValidStoppablePackage("com.whatsapp"))
        assertTrue(ShizukuBridge.isValidStoppablePackage("com.android.chrome"))
        assertTrue(ShizukuBridge.isValidStoppablePackage("com.instagram.android"))

        // Reject shell injection, traversal, and critical system/self packages
        assertFalse(ShizukuBridge.isValidStoppablePackage("com.whatsapp; rm -rf /"))
        assertFalse(ShizukuBridge.isValidStoppablePackage("com.whatsapp && id"))
        assertFalse(ShizukuBridge.isValidStoppablePackage("../../etc/passwd"))
        assertFalse(ShizukuBridge.isValidStoppablePackage(""))
        assertFalse(ShizukuBridge.isValidStoppablePackage("android"))
        assertFalse(ShizukuBridge.isValidStoppablePackage("com.android.systemui"))
        assertFalse(ShizukuBridge.isValidStoppablePackage("com.meego.launcher"))
    }

    @Test
    fun iconCacheKeySanitizesPathTraversalCharacters() {
        val key = IconPackEngine.buildCacheKey("../../evil", "com.foo:Main/Act", 1L)
        assertFalse(key.contains("/"))
        assertFalse(key.contains(".."))
        assertFalse(key.contains(":"))
    }
}
