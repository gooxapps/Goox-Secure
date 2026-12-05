package com.example

import android.app.admin.DevicePolicyManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.EnterpriseRole
import com.example.domain.ScreenLockPolicyLevel
import com.example.enterprise.AndroidEnterprisePolicyController
import com.example.enterprise.EnterpriseActionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EnterprisePolicyControllerTest {

    @Test
    fun `unenrolled device transparently reports Not supported on this device for all enterprise actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidEnterprisePolicyController(context)

        assertEquals(EnterpriseRole.UNENROLLED, controller.detectEnterpriseRole())

        val caps = controller.inspectCapabilities()
        assertEquals(EnterpriseRole.UNENROLLED, caps.role)
        assertFalse(caps.supportsScreenLockPolicy)
        assertFalse(caps.supportsCameraRestriction)
        assertFalse(caps.supportsUsbRestriction)
        assertFalse(caps.supportsAppRestrictions)
        assertFalse(caps.supportsManagedWifi)
        assertFalse(caps.supportsRemoteLock)
        assertFalse(caps.supportsManagedWipe)

        val results = listOf(
            controller.applyScreenLockPolicy(ScreenLockPolicyLevel.HIGH),
            controller.setCameraRestriction(true),
            controller.setUsbTransferRestriction(true),
            controller.setAppRestricted("com.vendor.sample", true),
            controller.configureManagedWifi("CorpWifi", "secret1234", true),
            controller.lockManagedDevice(),
            controller.wipeManagedDevice(),
        )

        results.forEach { result ->
            assertTrue("Expected NotSupported but got $result", result is EnterpriseActionResult.NotSupported)
            val msg = (result as EnterpriseActionResult.NotSupported).message
            assertTrue(
                "Expected message to mention 'Not supported on this device' but was: $msg",
                msg.contains("Not supported on this device"),
            )
        }
    }

    @Test
    fun `validates package names self-restriction and Wi-Fi SSID inputs before policy invocation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidEnterprisePolicyController(context)

        val invalidPkg = controller.setAppRestricted("../etc/passwd", true)
        assertTrue(invalidPkg is EnterpriseActionResult.ValidationRejected)

        val selfPkg = controller.setAppRestricted(context.packageName, true)
        assertTrue(selfPkg is EnterpriseActionResult.ValidationRejected)

        val blankSsid = controller.configureManagedWifi("   ", null, false)
        assertTrue(blankSsid is EnterpriseActionResult.ValidationRejected)

        val longSsid = controller.configureManagedWifi("a".repeat(33), null, false)
        assertTrue(longSsid is EnterpriseActionResult.ValidationRejected)
    }

    @Test
    fun `builds documented Android Enterprise Work Profile provisioning intent when unenrolled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidEnterprisePolicyController(context)

        val intent = controller.buildWorkProfileProvisioningIntent("Acme Corp")
        assertNotNull(intent)
        assertEquals(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE, intent?.action)
    }
}
