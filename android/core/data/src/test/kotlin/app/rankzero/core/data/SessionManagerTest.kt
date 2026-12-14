package app.rankzero.core.data

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.network.AuthRefreshApi
import com.google.common.truth.Truth.assertThat
import java.lang.reflect.Proxy
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SessionManagerTest {
    private class Store(var token: String?) : TokenStore {
        override suspend fun readRefreshToken() = token
        override suspend fun writeRefreshToken(token: String?) {
            this.token = token
        }
    }

    private val noRefresh = Proxy.newProxyInstance(AuthRefreshApi::class.java.classLoader, arrayOf(AuthRefreshApi::class.java)) { _, m, _ ->
        error("unexpected call ${m.name}")
    } as AuthRefreshApi

    @Test
    fun `a background job reads whether a Challenger is signed in from storage`() = runTest {
        assertThat(SessionManager(Store("refresh"), noRefresh).signedIn()).isTrue()
        assertThat(SessionManager(Store(null), noRefresh).signedIn()).isFalse()
    }

    @Test
    fun `after signing out or deleting the account, the jobs see no Challenger`() = runTest {
        val store = Store("refresh")
        val session = SessionManager(store, noRefresh)
        assertThat(session.signedIn()).isTrue()
        session.signOut()
        assertThat(session.signedIn()).isFalse()
        assertThat(store.token).isNull()
    }
}
