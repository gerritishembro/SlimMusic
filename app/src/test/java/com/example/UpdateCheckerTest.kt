package com.example

import com.example.echomusic.update.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun versionComparison() {
        assertTrue(UpdateChecker.isNewer("v1.1.1", "1.1.0"))
        assertTrue(UpdateChecker.isNewer("v1.2.0", "1.1.9"))
        assertTrue(UpdateChecker.isNewer("v2.0", "1.9.9"))
        assertFalse(UpdateChecker.isNewer("v1.1.0", "1.1.0"))
        assertFalse(UpdateChecker.isNewer("v1.0.3", "1.1.0"))
        assertFalse(UpdateChecker.isNewer("v1.1.0-beta", "1.1.0"))
        assertFalse(UpdateChecker.isNewer("not-a-version", "1.1.0"))
    }

    @Test
    fun parseVersionStripsPrefixAndSuffix() {
        assertEquals(listOf(1, 1, 1), UpdateChecker.parseVersion("v1.1.1"))
        assertEquals(listOf(1, 2), UpdateChecker.parseVersion("1.2-rc1"))
        assertEquals(emptyList<Int>(), UpdateChecker.parseVersion("abc"))
    }

    private fun releaseJson(
        tag: String = "v1.1.2",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: String = """[{"name":"SlimMusic.apk","size":12345,"browser_download_url":"https://example.com/SlimMusic.apk"}]"""
    ) = """
        {
          "tag_name": "$tag",
          "name": "SlimMusic $tag",
          "body": "SlimMusic 1.1.2\n\n- Faster start\n- Bug fixes",
          "draft": $draft,
          "prerelease": $prerelease,
          "assets": $assets
        }
    """.trimIndent()

    @Test
    fun parsesNewerReleaseWithApk() {
        val info = UpdateChecker.parseLatestRelease(releaseJson(), "1.1.1")
        assertNotNull(info)
        assertEquals("1.1.2", info!!.versionName)
        assertEquals("SlimMusic v1.1.2", info.title)
        assertEquals("https://example.com/SlimMusic.apk", info.apkUrl)
        assertEquals(12345L, info.sizeBytes)
        assertTrue(info.notes.contains("Faster start"))
    }

    @Test
    fun ignoresSameOrOlderRelease() {
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(tag = "v1.1.1"), "1.1.1"))
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(tag = "v1.0.3"), "1.1.1"))
    }

    @Test
    fun ignoresDraftAndPrerelease() {
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(draft = true), "1.1.1"))
        assertNull(UpdateChecker.parseLatestRelease(releaseJson(prerelease = true), "1.1.1"))
    }

    @Test
    fun ignoresReleaseWithoutApkAsset() {
        val noApk = releaseJson(assets = """[{"name":"notes.txt","size":10,"browser_download_url":"https://example.com/notes.txt"}]""")
        assertNull(UpdateChecker.parseLatestRelease(noApk, "1.1.1"))
        assertNull(UpdateChecker.parseLatestRelease("not json", "1.1.1"))
    }
}
