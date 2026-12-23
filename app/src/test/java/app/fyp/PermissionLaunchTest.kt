// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp

import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PermissionLaunchTest {
    /** Threw "Can only use lower 16 bits for requestCode" with the fragment version biometric depends on. */
    @Test fun aFragmentActivityCanAskForAPermission() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.activityResultRegistry.register("ask", ActivityResultContracts.RequestPermission()) {}.launch("android.permission.CAMERA")
    }
}
