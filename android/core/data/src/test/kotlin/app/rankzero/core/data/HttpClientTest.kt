package app.rankzero.core.data

import app.rankzero.core.data.auth.AuthInterceptor
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenAuthenticator
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.di.DataModule
import app.rankzero.core.data.network.ApiConfig
import app.rankzero.core.data.network.AuthRefreshApi
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import okhttp3.CookieJar
import org.junit.Test

/**
 * The APK leaves out OkHttp's public suffix list (`PublicSuffixDatabase.list`, 130 KB; the
 * `ignoreAssetsPatterns` in `app/build.gradle.kts`, docs/android-optimisation/PLAN.md item 6).
 * OkHttp reads that list only to check a cookie's domain and in `HttpUrl.topPrivateDomain()`, so
 * the app's clients must never keep cookies: with a cookie jar, the first cookie would crash.
 */
class HttpClientTest {
    private val noStore = object : TokenStore {
        override suspend fun readRefreshToken(): String? = null
        override suspend fun writeRefreshToken(token: String?) = Unit
    }
    private val noRefresh = Proxy.newProxyInstance(AuthRefreshApi::class.java.classLoader, arrayOf(AuthRefreshApi::class.java)) { _, m, _ ->
        error("unexpected call ${m.name}")
    } as AuthRefreshApi

    @Test
    fun `the clients keep no cookies, so OkHttp never needs its public suffix list`() {
        for (logging in listOf(false, true)) {
            val plain = DataModule.plainClient(ApiConfig("https://api.example.invalid/", enableHttpLogging = logging))
            val session = SessionManager(noStore, noRefresh)
            val authed = DataModule.authedClient(plain, AuthInterceptor(session), TokenAuthenticator(session))
            assertThat(plain.cookieJar).isSameInstanceAs(CookieJar.NO_COOKIES)
            assertThat(authed.cookieJar).isSameInstanceAs(CookieJar.NO_COOKIES)
        }
    }
}
