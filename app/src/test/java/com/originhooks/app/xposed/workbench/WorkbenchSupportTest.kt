package com.originhooks.app.xposed.workbench

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkbenchSupportTest {

    @Test
    fun workbenchRequiresOriginOs6Sdk36() {
        // OriginOS 5 (Android 15 / SDK 35) must not be treated as supported.
        assertFalse(WorkbenchSupport.isSupported(35))
        assertFalse(WorkbenchSupport.isSupported(34))
        // OriginOS 6 (SDK 36) and newer are supported.
        assertTrue(WorkbenchSupport.isSupported(36))
        assertTrue(WorkbenchSupport.isSupported(37))
    }
}
