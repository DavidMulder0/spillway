package com.spillway.ui.xiaomi

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceBrandDetectionTest {

    @Test
    fun detectsXiaomiFamilyAndSecurityCenterFallback() {
        assertEquals(DeviceBrand.XIAOMI, XiaomiPermissionHelper.detectDeviceBrand("Xiaomi", "Xiaomi"))
        assertEquals(DeviceBrand.XIAOMI, XiaomiPermissionHelper.detectDeviceBrand("Xiaomi", "Redmi"))
        assertEquals(DeviceBrand.XIAOMI, XiaomiPermissionHelper.detectDeviceBrand("POCO", "poco"))
        assertEquals(
            DeviceBrand.XIAOMI,
            XiaomiPermissionHelper.detectDeviceBrand("Unknown", "Unknown", hasMiuiSecurityCenter = true)
        )
    }

    @Test
    fun detectsSamsung() {
        assertEquals(DeviceBrand.SAMSUNG, XiaomiPermissionHelper.detectDeviceBrand("samsung", "samsung"))
        assertEquals(DeviceBrand.SAMSUNG, XiaomiPermissionHelper.detectDeviceBrand("SAMSUNG", "Galaxy"))
    }

    @Test
    fun detectsPriority1OemFamilies() {
        assertEquals(DeviceBrand.OPPO_FAMILY, XiaomiPermissionHelper.detectDeviceBrand("OPPO", "OPPO"))
        assertEquals(DeviceBrand.OPPO_FAMILY, XiaomiPermissionHelper.detectDeviceBrand("OnePlus", "OnePlus"))
        assertEquals(DeviceBrand.OPPO_FAMILY, XiaomiPermissionHelper.detectDeviceBrand("realme", "realme"))

        assertEquals(DeviceBrand.VIVO_FAMILY, XiaomiPermissionHelper.detectDeviceBrand("vivo", "vivo"))
        assertEquals(DeviceBrand.VIVO_FAMILY, XiaomiPermissionHelper.detectDeviceBrand("vivo", "iQOO"))

        assertEquals(DeviceBrand.HONOR_HUAWEI, XiaomiPermissionHelper.detectDeviceBrand("HONOR", "HONOR"))
        assertEquals(DeviceBrand.HONOR_HUAWEI, XiaomiPermissionHelper.detectDeviceBrand("HUAWEI", "HUAWEI"))
    }

    @Test
    fun detectsNothingAndGenericFallback() {
        assertEquals(DeviceBrand.NOTHING, XiaomiPermissionHelper.detectDeviceBrand("Nothing", "Nothing"))
        assertEquals(DeviceBrand.GENERIC, XiaomiPermissionHelper.detectDeviceBrand("Google", "google"))
        assertEquals(DeviceBrand.GENERIC, XiaomiPermissionHelper.detectDeviceBrand("motorola", "motorola"))
        assertEquals(DeviceBrand.GENERIC, XiaomiPermissionHelper.detectDeviceBrand("", ""))
    }
}
