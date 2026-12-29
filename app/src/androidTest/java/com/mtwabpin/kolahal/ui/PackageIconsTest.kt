// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.ComponentName
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.ui.home.AppIcons
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The icons Usage and a card's rows share: kept once read, and dropped when they may no longer be right. */
@RunWith(AndroidJUnit4::class)
class PackageIconsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = AppRepository.get(context)
    private val pkg = context.packageName

    @Before
    fun setUp() {
        repo.standInForTests(emptyList())
        assertNotNull(installedIcon(context, pkg, PX))
        assertNotNull("the icon isn't kept", keptIcon(context, pkg, PX))
    }

    @After
    fun tearDown() = repo.standInForTests(null)

    @Test
    fun anUpdatedAppsIconIsReadAgain() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            AppIcons.sync(-2, emptySet())
            AppIcons.sync(-3, setOf("com.example.other"))
            assertNotNull("another app's update dropped it", keptIcon(context, pkg, PX))
            AppIcons.sync(-4, setOf(pkg))
        }
        assertNull("the old icon is still kept", keptIcon(context, pkg, PX))
    }

    /** What an uninstall and a private space locked again do to the list. */
    @Test
    fun anIconGoesWhenTheListOfAppsChanges() {
        val app = AppEntry(
            "Stand-in",
            ComponentName("com.example.standin", "com.example.standin.Main"),
            Profile(Process.myUserHandle(), 0, ProfileKind.PERSONAL, false),
        )
        repo.standInForTests(listOf(app))
        assertNull("an icon read under the list before is still kept", keptIcon(context, pkg, PX))
    }

    private companion object {
        const val PX = 40
    }
}
