package com.music.raaga

import com.music.raaga.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAssetSelectionTest {

    private val release = Json.parseToJsonElement(
        """
        {"assets":[
          {"name":"Raaga-prod-universal-release.apk","browser_download_url":"https://x/universal","url":"https://api/u","state":"uploaded","digest":"sha256:${"a".repeat(64)}","size":100},
          {"name":"Raaga-prod-arm64-v8a-release.apk","browser_download_url":"https://x/arm64","url":"https://api/a64","state":"uploaded","digest":"sha256:${"b".repeat(64)}","size":70},
          {"name":"Raaga-prod-armeabi-v7a-release.apk","browser_download_url":"https://x/arm","url":"https://api/a32","state":"uploaded","digest":"sha256:${"c".repeat(64)}","size":60},
          {"name":"Raaga-tv-prod-release.apk","browser_download_url":"https://x/tv","url":"https://api/tv","state":"uploaded","digest":"sha256:${"d".repeat(64)}","size":90}
        ]}
        """.trimIndent(),
    ).jsonObject

    @Test
    fun `selected asset preserves published sha256 digest and size`() {
        val asset = AppUpdateChecker.selectApkAsset(
            release = release,
            isDevFlavor = false,
            isTv = false,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertEquals("Raaga-prod-arm64-v8a-release.apk", asset?.name)
        assertEquals("b".repeat(64), asset?.sha256)
        assertEquals(70L, asset?.size)
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("com.music.raaga", "com.music.raaga"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage("com.music.raaga", "com.dev.raaga"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "com.music.raaga"))
    }

    @Test
    fun `mismatched flavor or device apk is never selected`() {
        val devOnly = Json.parseToJsonElement(
            """
            {"assets":[
              {"name":"Raaga-dev-arm64-v8a-debug.apk","browser_download_url":"https://x/dev","url":"https://api/dev","state":"uploaded","size":100}
            ]}
            """.trimIndent(),
        ).jsonObject
        assertEquals(
            null,
            AppUpdateChecker.selectApkAsset(
                release = devOnly,
                isDevFlavor = false,
                isTv = false,
                supportedAbis = listOf("arm64-v8a"),
            ),
        )
    }

    @Test
    fun `forced check on same version exposes manualNotice without setting available badge`() {
        AppUpdateChecker.clearManualNotice()
        val sameVersionRelease = Json.parseToJsonElement(
            """
            {
              "tag_name": "v2.1.7",
              "html_url": "https://github.com/Astrionix/RaagaX/releases/tag/v2.1.7",
              "body": "Notes",
              "assets": [
                {"name":"Raaga-prod-arm64-v8a-release.apk","browser_download_url":"https://x/arm64","url":"https://api/a64","state":"uploaded","size":70}
              ]
            }
            """.trimIndent(),
        ).jsonObject

        assertNull(
            AppUpdateChecker.selectCandidateRelease(
                releases = listOf(sameVersionRelease),
                currentVersion = "2.1.7",
                force = false,
                isDevFlavor = false,
                isTv = false,
                supportedAbis = listOf("arm64-v8a"),
            ),
        )

        val candidate = AppUpdateChecker.selectCandidateRelease(
            releases = listOf(sameVersionRelease),
            currentVersion = "2.1.7",
            force = true,
            isDevFlavor = false,
            isTv = false,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertEquals("2.1.7", candidate?.version)

        val result = AppUpdateChecker.applyCheckCandidate(
            candidate = candidate,
            currentVersion = "2.1.7",
            force = true,
        )
        assertTrue(result is AppUpdateChecker.CheckResult.UpdateAvailable)
        assertNull(AppUpdateChecker.available.value)
        assertEquals("2.1.7", AppUpdateChecker.manualNotice.value?.version)
        assertEquals("https://x/arm64", AppUpdateChecker.manualNotice.value?.apkUrl)
    }

    @Test
    fun `expanded assets html fallback selects flavor and ABI matching apk`() {
        val html = """
            <ul>
              <li><a href="/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-dev-arm64-v8a-debug.apk">dev</a></li>
              <li><a href="/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-prod-arm64-v8a-release.apk">prod</a></li>
              <li><a href="/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-prod-universal-release.apk">univ</a></li>
            </ul>
        """.trimIndent()
        val prod = AppUpdateChecker.parseExpandedAssetsHtml(
            html = html,
            isDevFlavor = false,
            isTv = false,
            supportedAbis = listOf("arm64-v8a"),
        )
        assertEquals("Raaga-prod-arm64-v8a-release.apk", prod?.name)
        assertEquals(
            "https://github.com/Astrionix/RaagaX/releases/download/v2.1.7/Raaga-prod-arm64-v8a-release.apk",
            prod?.browserUrl,
        )
    }
}
