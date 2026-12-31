// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.Manifest
import android.content.pm.PackageInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** On a device: GitHub's answer is read with Android's JSON, and an APK file's signers depend on the Android version. */
@RunWith(AndroidJUnit4::class)
class UpdateReleaseTest {
    @get:Rule
    val logLines = LogLinesSince()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** `update install` in the build from Google Play names the command that opens its page, and Copy gives it. */
    @Test
    fun thePlayBuildSaysWhereUpdatesComeFrom() {
        PlayUpdate(context).run(listOf("install"))
        val said = LogRepository.get(context).recent(50, afterId = logLines.start).single { it.text.startsWith("Updates come from") }
        assertEquals("Updates come from Google Play\n'update' opens its page", said.text)
        assertEquals("update", said.ctx.values[LogContext.COPY])
    }

    private fun answer(
        tag: String = "v0.4.11",
        name: String = "kolahal-0.4.11.apk",
        url: String = "https://github.com/mtwabpin/kolahal/releases/download/v0.4.11/kolahal-0.4.11.apk",
        size: String = "11021042",
        digest: String = "\"digest\": \"sha256:abc\",",
    ) = """{ "tag_name": "$tag", "assets": [
        { "name": "kolahal-0.4.11-play.apk", "browser_download_url": "https://github.com/x/play.apk", "size": 5 },
        { "name": "$name", "browser_download_url": "$url", $digest "size": $size }
    ] }"""

    private fun refused(json: String, message: String) {
        val error =
            assertThrows(IllegalStateException::class.java) { UpdateCommands.parseRelease(json) }
        assertTrue(error.message, message in error.message.orEmpty())
    }

    @Test
    fun itTakesTheFullBuildsApk() {
        val release = UpdateCommands.parseRelease(answer())
        assertEquals("0.4.11", release.version)
        assertEquals(
            "https://github.com/mtwabpin/kolahal/releases/download/v0.4.11/kolahal-0.4.11.apk",
            release.url
        )
        assertEquals(11021042L, release.size)
        assertEquals("abc", release.digest)
    }

    @Test
    fun aChecksumIsOptional() {
        assertNull(UpdateCommands.parseRelease(answer(digest = "")).digest)
        assertNull(UpdateCommands.parseRelease(answer(digest = "\"digest\": \"md5:abc\",")).digest)
    }

    @Test
    fun whatItWontTake() {
        refused("[]", "answer can't be read")
        refused("""{ "assets": [] }""", "no version")
        refused(answer(tag = "nightly"), "no valid version")
        refused(answer(tag = "v0.4"), "no valid version")
        refused(answer(tag = "v0.4.11-dev"), "no valid version")
        refused("""{ "tag_name": "v0.4.11" }""", "no files")
        refused(answer(name = "other.apk"), "no APK")
        refused(
            answer(url = "http://github.com/mtwabpin/kolahal/releases/download/v0.4.11/a.apk"),
            "isn't one of Kolahal's releases"
        )
        refused(answer(url = "https://example.com/a.apk"), "isn't one of Kolahal's releases")
        refused(
            answer(url = "https://github.com.example.com/a.apk"),
            "isn't one of Kolahal's releases"
        )
        refused(
            answer(url = "https://github.com/someone/else/releases/download/v0.4.11/a.apk"),
            "isn't one of Kolahal's releases"
        )
        refused(
            answer(url = "https://github.com/mtwabpin/kolahal/releases/download/../../../../someone/else/a.apk"),
            "isn't one of Kolahal's releases"
        )
        refused(
            answer(url = "https://github.com/mtwabpin/kolahal/releases/download/%2e%2e/%2e%2e/%2e%2e/%2e%2e/someone/else/a.apk"),
            "isn't one of Kolahal's releases"
        )
        refused(answer(size = "0"), "empty or over 100 MB")
        refused(answer(size = "999999999999"), "empty or over 100 MB")
    }

    /** This test's own APK is the release here: each check is reached with the ones before it passing. A wrong signer needs a second signed APK. */
    @Test
    fun whatItWontInstall() {
        fun fileRefused(apk: File, release: UpdateCommands.Release, message: String) {
            val error = assertThrows(IllegalStateException::class.java) {
                UpdateCommands.verify(
                    context,
                    apk,
                    release
                )
            }
            assertTrue(error.message, message in error.message.orEmpty())
        }

        val apk = File(context.packageCodePath)
        val release = UpdateCommands.Release(
            UpdateCommands.installedPackage(context).versionName!!,
            "",
            apk.length(),
            null
        )
        fileRefused(apk, release.copy(size = apk.length() + 1), "isn't the size")
        fileRefused(apk, release.copy(digest = "00"), "checksum")
        fileRefused(apk, release.copy(version = "99.0.0"), "isn't version")
        fileRefused(apk, release, "isn't newer")

        val notAnApk = File(context.cacheDir, "not-an-apk.apk").apply { writeText("not an APK") }
        try {
            fileRefused(notAnApk, release.copy(size = notAnApk.length()), "isn't a valid APK")
        } finally {
            notAnApk.delete()
        }
    }

    /** The Play build has the same version and key: only what it asks for tells them apart. */
    @Test
    fun thePlayBuildIsntTheFullBuild() {
        assertTrue(
            UpdateCommands.isFullBuild(
                UpdateCommands.apkPackageInfo(
                    context,
                    File(context.packageCodePath)
                )!!
            )
        )
        assertFalse(UpdateCommands.isFullBuild(PackageInfo().apply {
            requestedPermissions = arrayOf(Manifest.permission.INTERNET)
        }))
        assertFalse(UpdateCommands.isFullBuild(PackageInfo()))
    }

    /** Below Android 11, GET_SIGNING_CERTIFICATES gives nothing for an APK file, and `update install` failed after the download. */
    @Test
    fun anApkFilesSignersAreRead() {
        val apk = UpdateCommands.apkPackageInfo(context, File(context.packageCodePath))!!
        val signers = UpdateCommands.signerDigests(apk)
        assertTrue(signers.isNotEmpty())
        assertEquals(
            UpdateCommands.signerDigests(UpdateCommands.installedPackage(context)),
            signers
        )
    }
}
