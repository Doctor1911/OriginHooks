package com.originhooks.app.xposed.workbench

import android.os.Build

/**
 * Version gate for Origin Workbench. The feature depends on OriginOS 6+ framework
 * classes and fields (VivoMultiTaskConstants, VivoFreeformUtil.SUPPORT_VIVO_MULTI_TASK),
 * which do not exist on OriginOS 5 (Android 15 / SDK 35).
 */
internal object WorkbenchSupport {
    const val MIN_SDK_INT = 36

    fun isSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_SDK_INT
}
