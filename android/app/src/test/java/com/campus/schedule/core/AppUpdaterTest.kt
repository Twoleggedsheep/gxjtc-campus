package com.campus.schedule.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun comparesSemanticVersionsNumerically() {
        assertTrue(AppUpdater.isNewerVersion("v3.6.0", "3.5.0"))
        assertTrue(AppUpdater.isNewerVersion("3.10.0", "3.9.9"))
        assertTrue(AppUpdater.isNewerVersion("v3.6.1", "3.6"))
        assertTrue(AppUpdater.isNewerVersion("v3.6.0", "3.6.0-beta.1"))

        assertFalse(AppUpdater.isNewerVersion("v3.5.0", "3.5.0"))
        assertFalse(AppUpdater.isNewerVersion("v3.4.4", "3.5.0"))
        assertFalse(AppUpdater.isNewerVersion("v3.6", "3.6.0"))
        assertFalse(AppUpdater.isNewerVersion("v3.6.0-rc.1", "3.6.0"))
        assertFalse(AppUpdater.isNewerVersion("invalid", "3.5.0"))
    }

    @Test
    fun parsesLatestReleasePreferringCampusApkAndDigest() {
        val sha = "8012F614A48628006086E2D70752664A5A351EA826879B36DCCCFBB0F194FA03"
        val json = """
            {
              "tag_name": "v3.6.0",
              "name": "Campus v3.6.0",
              "body": "新增一键更新功能",
              "html_url": "https://github.com/Twoleggedsheep/gxjtc-campus/releases/tag/v3.6.0",
              "published_at": "2026-12-23T01:00:00Z",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "debug.apk",
                  "size": 1000000,
                  "browser_download_url": "https://github.com/Twoleggedsheep/gxjtc-campus/releases/download/v3.6.0/debug.apk"
                },
                {
                  "name": "Campus.apk",
                  "size": 2321023,
                  "digest": "sha256:${sha.lowercase()}",
                  "browser_download_url": "https://github.com/Twoleggedsheep/gxjtc-campus/releases/download/v3.6.0/Campus.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdater.parseLatestReleaseJson(json)
        assertNotNull(info)
        assertEquals("v3.6.0", info!!.tagName)
        assertEquals("3.6.0", info.versionName)
        assertEquals("Campus.apk", info.apkName)
        assertEquals(2321023L, info.apkSizeBytes)
        assertEquals(sha, info.apkSha256)
        assertTrue(info.apkUrl!!.endsWith("/Campus.apk"))
    }

    @Test
    fun fallsBackToSha256InReleaseNotesWhenAssetDigestMissing() {
        val sha = "8012F614A48628006086E2D70752664A5A351EA826879B36DCCCFBB0F194FA03"
        val json = """
            {
              "tag_name": "v3.6.0",
              "name": "Campus v3.6.0",
              "body": "- SHA-256：`$sha`",
              "html_url": "https://github.com/Twoleggedsheep/gxjtc-campus/releases/tag/v3.6.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "Campus.apk",
                  "size": 2321023,
                  "browser_download_url": "https://github.com/Twoleggedsheep/gxjtc-campus/releases/download/v3.6.0/Campus.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdater.parseLatestReleaseJson(json)
        assertNotNull(info)
        assertEquals(sha, info!!.apkSha256)
    }

    @Test
    fun ignoresDraftAndPrerelease() {
        val draftJson = """{"tag_name":"v3.7.0","draft":true,"prerelease":false,"assets":[]}"""
        val preJson = """{"tag_name":"v3.7.0-beta.1","draft":false,"prerelease":true,"assets":[]}"""
        assertNull(AppUpdater.parseLatestReleaseJson(draftJson))
        assertNull(AppUpdater.parseLatestReleaseJson(preJson))
    }

    @Test
    fun enforcesTrustedHttpsGithubHosts() {
        assertTrue(AppUpdater.isTrustedDownloadUrl("https://github.com/Twoleggedsheep/gxjtc-campus/releases/download/v3.5.0/Campus.apk"))
        assertTrue(AppUpdater.isTrustedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertTrue(AppUpdater.isTrustedDownloadUrl("https://release-assets.githubusercontent.com/foo.apk"))

        assertFalse(AppUpdater.isTrustedDownloadUrl("http://github.com/Twoleggedsheep/gxjtc-campus/releases/download/v3.5.0/Campus.apk"))
        assertFalse(AppUpdater.isTrustedDownloadUrl("https://evil-github.com/Campus.apk"))
        assertFalse(AppUpdater.isTrustedDownloadUrl("https://evil.example.com/github.com/Campus.apk"))

        val untrustedJson = """
            {
              "tag_name": "v3.6.0",
              "html_url": "https://evil.example.com/release",
              "assets": [
                {
                  "name": "Campus.apk",
                  "size": 2000000,
                  "browser_download_url": "https://evil.example.com/Campus.apk"
                }
              ]
            }
        """.trimIndent()
        val info = AppUpdater.parseLatestReleaseJson(untrustedJson)
        assertNotNull(info)
        assertNull(info!!.apkUrl)
        assertEquals(AppUpdater.RELEASES_PAGE_URL, info.htmlUrl)
    }

    @Test
    fun formatsByteSizesReadably() {
        assertEquals("", AppUpdater.formatBytes(0L))
        assertEquals("500 KB", AppUpdater.formatBytes(500L * 1024L))
        assertEquals("2.21 MB", AppUpdater.formatBytes(2_321_023L))
    }
}
