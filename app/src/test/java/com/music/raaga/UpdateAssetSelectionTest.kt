package com.music.raaga

import com.music.raaga.data.AppUpdateChecker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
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
}
