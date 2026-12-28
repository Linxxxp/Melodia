package com.lin0721.linmusic.core.update.data

import com.lin0721.linmusic.core.update.domain.UpdateError
import com.lin0721.linmusic.core.update.domain.apkDownloadSources
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class UpdateRepositoryTest {

    private val releasesJson = """
        [
          {"tag_name":"v2.0.0-beta.3","body":"beta3","prerelease":true,"html_url":"https://example.com/beta3"},
          {"tag_name":"v2.1.0","draft":true,"html_url":"https://example.com/draft"},
          {"tag_name":"nightly","html_url":"https://example.com/nightly"},
          {"tag_name":"v1.13.0","body":"stable","html_url":"https://example.com/stable"},
          {"tag_name":"v1.12.1","html_url":""}
        ]
    """.trimIndent()

    private fun withRepository(body: String, block: suspend (UpdateRepository) -> Unit) = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(body))
            val json = Json { ignoreUnknownKeys = true }
            val api = Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(OkHttpClient())
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GithubReleaseApi::class.java)
            block(UpdateRepository(api))
        }
    }

    @Test
    fun `正式版渠道忽略预发布与草稿`() = withRepository(releasesJson) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1120199, allowPrerelease = false).getOrThrow()
        assertEquals("v1.13.0", info?.versionName)
        assertEquals("https://example.com/stable", info?.releasePageUrl)
    }

    @Test
    fun `预发布渠道取版本号最大的一条`() = withRepository(releasesJson) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1130099, allowPrerelease = true).getOrThrow()
        assertEquals("v2.0.0-beta.3", info?.versionName)
        assertTrue(info?.isPrerelease == true)
    }

    @Test
    fun `当前版本不低于最新版时无更新`() = withRepository(releasesJson) { repo ->
        assertNull(repo.fetchLatestUpdate(currentVersionCode = 1130099, allowPrerelease = false).getOrThrow())
    }

    @Test
    fun `html_url为空时拼接tag页地址`() = withRepository("""[{"tag_name":"v1.12.1","html_url":""}]""") { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals("${UpdateRepository.RELEASES_URL}/tag/v1.12.1", info?.releasePageUrl)
    }

    @Test
    fun `响应异常时返回失败结果`() = withRepository("not json") { repo ->
        assertTrue(repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = true).isFailure)
    }

    @Test
    fun `解析 APK 资产并忽略非 APK 文件`() = withRepository(
        """
        [{
          "tag_name":"v3.5.0",
          "body":"notes",
          "html_url":"https://example.com/v3.5.0",
          "assets":[
            {"name":"notes.txt","browser_download_url":"https://example.com/notes.txt","size":12},
            {"name":"Melodia-3.5.0.apk","browser_download_url":"https://example.com/Melodia-3.5.0.apk","size":123456},
            {"name":"Melodia-3.5.0-arm64.apk","browser_download_url":"https://example.com/arm64.apk","size":999}
          ]
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals("v3.5.0", info?.versionName)
        assertEquals("notes", info?.changelog)
        assertEquals("https://example.com/Melodia-3.5.0.apk", info?.apkUrl)
        assertEquals("Melodia-3.5.0.apk", info?.apkName)
        assertEquals(123456L, info?.apkSize)
        assertTrue(info?.hasApkAsset == true)
    }

    @Test
    fun `release 缺少 APK 资产时标记为无资产`() = withRepository(
        """[{"tag_name":"v3.5.0","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt"}]}]"""
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertFalse(info?.hasApkAsset == true)
        assertNull(info?.apkUrl)
    }

    @Test
    fun `相同 versionName 不提示更新`() = withRepository(
        """[{"tag_name":"v3.4.0","html_url":"https://example.com/v3.4.0"}]"""
    ) { repo ->
        // 本地默认 versionCode 3040000 与 CI 推导的 3040099 不同，但 versionName 相同应视为已是最新
        val info = repo.fetchLatestUpdate(
            currentVersionCode = 3040000,
            allowPrerelease = false,
            currentVersionName = "3.4.0"
        ).getOrThrow()
        assertNull(info)
    }

    @Test
    fun `优先使用发布说明里的 jsDelivr 直链`() = withRepository(
        """
        [{
          "tag_name":"3.5.9",
          "body":"更新说明\nCDN 直链：https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.9/dist/Melodia-v3.5.9-release.apk 备用",
          "html_url":"https://example.com/3.5.9",
          "assets":[{"name":"Melodia-v3.5.9-release.apk","browser_download_url":"https://example.com/a.apk","size":10241521}]
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.9/dist/Melodia-v3.5.9-release.apk",
            info?.cdnUrl
        )
        // 下载候选源顺序：原始资产在前、jsDelivr 兜底（该资产非 GitHub 域名，不套反代前缀）
        assertEquals(
            listOf(
                "https://example.com/a.apk",
                "https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.9/dist/Melodia-v3.5.9-release.apk"
            ),
            info?.downloadSources
        )
    }

    @Test
    fun `GitHub 资产派生下载源时反代前缀优先`() {
        // GitHub Release 资产 → 反代前缀（ghfast、gh-proxy）→ GitHub 原始 → jsDelivr
        val apkUrl = "https://github.com/Linxxxp/Melodia/releases/download/3.5.13/Melodia-v3.5.13-release.apk"
        val cdnUrl = "https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.13/dist/Melodia-v3.5.13-release.apk"
        assertEquals(
            listOf(
                "https://ghfast.top/$apkUrl",
                "https://gh-proxy.com/$apkUrl",
                apkUrl,
                cdnUrl
            ),
            apkDownloadSources(apkUrl, cdnUrl)
        )
        // 非 GitHub 资产的直链不套反代前缀，原样在前
        assertEquals(
            listOf("https://example.com/a.apk", cdnUrl),
            apkDownloadSources("https://example.com/a.apk", cdnUrl)
        )
        // 只有 jsDelivr 时单独作为唯一源
        assertEquals(listOf(cdnUrl), apkDownloadSources(null, cdnUrl))
        // 空输入为空列表
        assertTrue(apkDownloadSources(null, null).isEmpty())
    }

    @Test
    fun `发布说明未写直链时按 dist 约定拼接 jsDelivr 地址`() = withRepository(
        """
        [{
          "tag_name":"3.5.9",
          "body":"普通更新说明",
          "html_url":"https://example.com/3.5.9",
          "assets":[{"name":"Melodia-v3.5.9-release.apk","browser_download_url":"https://example.com/a.apk","size":10241521}]
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.9/dist/Melodia-v3.5.9-release.apk",
            info?.cdnUrl
        )
    }

    @Test
    fun `没有 APK 资产时不拼接 jsDelivr 地址`() = withRepository(
        """[{"tag_name":"3.5.9","body":"仅说明","html_url":"https://example.com/3.5.9"}]"""
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertNull(info?.cdnUrl)
        assertFalse(info?.hasApkAsset == true)
        assertTrue(info?.downloadSources.isNullOrEmpty())
    }

    @Test
    fun `jsDelivr 解析只认本仓库且拒绝非法 tag`() {
        // 非本仓库或非 APK 的 jsDelivr 地址不采纳
        assertNull(UpdateRepository.jsDelivrApkUrl("https://cdn.jsdelivr.net/gh/other/repo@1.0/x.apk"))
        assertNull(UpdateRepository.jsDelivrApkUrl("https://cdn.jsdelivr.net/npm/pkg@1.0/x.apk"))
        assertNull(UpdateRepository.jsDelivrApkUrl(""))
        // tag 含非法字符（空格/斜杠）时不按约定拼接，避免拼出错误地址
        assertNull(UpdateRepository.jsDelivrUrlFor("3.5 9", "a.apk"))
        assertNull(UpdateRepository.jsDelivrUrlFor("3.5.9", "a.txt"))
        assertNull(UpdateRepository.jsDelivrUrlFor("", "a.apk"))
        assertEquals(
            "https://cdn.jsdelivr.net/gh/Linxxxp/Melodia@3.5.9/dist/a.apk",
            UpdateRepository.jsDelivrUrlFor("3.5.9", "a.apk")
        )
    }

    @Test
    fun `解析发布说明里的 SHA-256 校验值`() = withRepository(
        """
        [{
          "tag_name":"3.5.9",
          "body":"更新说明\nSHA-256: ca8604dbf9bfcf7b736a4457f8742898e53801aa6ddbb1dd7d83c6b84411c227",
          "html_url":"https://example.com/3.5.9",
          "assets":[{"name":"Melodia-v3.5.9-release.apk","browser_download_url":"https://example.com/a.apk","size":1}]
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals(
            "ca8604dbf9bfcf7b736a4457f8742898e53801aa6ddbb1dd7d83c6b84411c227",
            info?.apkSha256
        )
        // 没写校验值时保持为空，下载端跳过该项校验
        assertNull(UpdateRepository.declaredSha256("普通更新说明"))
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            UpdateRepository.declaredSha256("SHA256=0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF")
        )
    }

    @Test
    fun `versionName 更高时提示更新`() = withRepository(
        """[{"tag_name":"v3.5.0","html_url":"https://example.com/v3.5.0"}]"""
    ) { repo ->
        val info = repo.fetchLatestUpdate(
            currentVersionCode = 3040000,
            allowPrerelease = false,
            currentVersionName = "3.4.0"
        ).getOrThrow()
        assertEquals("v3.5.0", info?.versionName)
    }

    @Test
    fun `限流与网络异常分类`() = runTest {
        MockWebServer().use { server ->
            val json = Json { ignoreUnknownKeys = true }
            val api = Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(OkHttpClient.Builder().retryOnConnectionFailure(false).build())
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GithubReleaseApi::class.java)
            val repo = UpdateRepository(api)

            server.enqueue(
                MockResponse()
                    .setResponseCode(403)
                    .setHeader("X-RateLimit-Remaining", "0")
                    .setBody("""{"message":"API rate limit exceeded"}""")
            )
            val rateLimited = repo.fetchLatestUpdate(1, false).exceptionOrNull()
            assertTrue(rateLimited is UpdateError.RateLimited)

            server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
            val httpError = repo.fetchLatestUpdate(1, false).exceptionOrNull()
            assertEquals(404, (httpError as UpdateError.Http).code)

            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            val networkError = repo.fetchLatestUpdate(1, false).exceptionOrNull()
            assertTrue(networkError is UpdateError.Network)
        }
    }

    @Test
    fun `更新源为 Linxxxp 仓库`() {
        assertEquals("Linxxxp", UpdateRepository.GITHUB_OWNER)
        assertEquals("Melodia", UpdateRepository.GITHUB_REPO)
        assertEquals("https://github.com/Linxxxp/Melodia/releases", UpdateRepository.RELEASES_URL)
    }
}
