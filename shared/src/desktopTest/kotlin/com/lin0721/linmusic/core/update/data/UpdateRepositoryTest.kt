package com.lin0721.linmusic.core.update.data

import com.lin0721.linmusic.core.update.domain.UpdateError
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
    fun `从发布说明解析 GoFile 镜像链接`() = withRepository(
        """
        [{
          "tag_name":"v3.5.7",
          "body":"更新说明\n下载镜像：https://gofile.io/d/AbCdEf1 备用",
          "html_url":"https://example.com/v3.5.7"
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals("https://gofile.io/d/AbCdEf1", info?.mirrorUrl)
        assertTrue(info?.hasMirror == true)
    }

    @Test
    fun `GoFile 镜像链接大小写宽松且只取第一条`() = withRepository(
        """
        [{
          "tag_name":"v3.5.7",
          "body":"第一条 https://www.gofile.io/d/mirror1 第二条 https://GOFILE.IO/d/mirror2",
          "html_url":"https://example.com/v3.5.7"
        }]
        """.trimIndent()
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertEquals("https://www.gofile.io/d/mirror1", info?.mirrorUrl)
    }

    @Test
    fun `发布说明无镜像链接时 mirrorUrl 为空`() = withRepository(
        """[{"tag_name":"v3.5.7","body":"普通更新说明","html_url":"https://example.com/v3.5.7"}]"""
    ) { repo ->
        val info = repo.fetchLatestUpdate(currentVersionCode = 1, allowPrerelease = false).getOrThrow()
        assertNull(info?.mirrorUrl)
        assertFalse(info?.hasMirror == true)
    }

    @Test
    fun `镜像解析不匹配非 GoFile 链接`() {
        assertNull(UpdateRepository.goFileMirrorUrl("https://example.com/d/abc123"))
        assertNull(UpdateRepository.goFileMirrorUrl("https://gofile.io/other/abc"))
        assertNull(UpdateRepository.goFileMirrorUrl(""))
        // 直接解析纯函数：带 www 与不带 www 都能命中
        assertEquals(
            "https://gofile.io/d/x9y8",
            UpdateRepository.goFileMirrorUrl("镜像 https://gofile.io/d/x9y8 结束")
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
