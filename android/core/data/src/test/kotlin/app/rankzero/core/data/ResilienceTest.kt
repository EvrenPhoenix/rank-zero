package app.rankzero.core.data

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenAuthenticator
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.RefreshRequest
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.repository.userMessage
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException

class ErrorMessageTest {
    private fun httpError(code: Int, body: String): HttpException =
        HttpException(
            retrofit2.Response.error<Unit>(code, body.toResponseBody("application/json".toMediaType())),
        )

    @Test
    fun `parses nested error message including spaces, escaped quotes and unicode`() {
        assertThat(httpError(400, """{ "error": { "code": "bad_request", "message": "Name \"Rank\" isn't allowed \u2713" } }""").userMessage())
            .isEqualTo("Name \"Rank\" isn't allowed \u2713")
    }

    @Test
    fun `falls back cleanly on non-JSON, blank message, or network error`() {
        assertThat(httpError(502, "<html>Bad Gateway</html>").userMessage())
            .isEqualTo("We couldn't complete that right now (error 502). Please try again.")
        assertThat(httpError(400, """{"error":{"message":"   "}}""").userMessage())
            .isEqualTo("We couldn't complete that right now (error 400). Please try again.")
        assertThat(IOException("timeout").userMessage())
            .isEqualTo("No connection. Please check your internet and try again.")
    }
}

class TokenAuthenticatorTest {
    private class FakeTokenStore(var token: String? = "r1") : TokenStore {
        override suspend fun readRefreshToken(): String? = token
        override suspend fun writeRefreshToken(token: String?) { this.token = token }
    }

    private fun response(code: Int, token: String?, prior: Response? = null): Response {
        val req = Request.Builder()
            .url("https://example.com/v1/me")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("msg")
            .priorResponse(prior)
            .build()
    }

    @Test
    fun `retries 401 after redirect but stops after one prior 401`() = runTest {
        var refreshes = 0
        val session = SessionManager(
            FakeTokenStore("r1"),
            object : AuthRefreshApi {
                override suspend fun refresh(body: RefreshRequest): TokenPairDto {
                    refreshes++
                    return TokenPairDto("fresh-token", "r2", 900, sessionId = "s2", isNewUser = false)
                }
            },
        )
        session.onSignedIn(TokenPairDto("stale-token", "r1", 900, sessionId = "s1", isNewUser = false))
        val authenticator = TokenAuthenticator(session)

        val afterRedirect = response(401, "stale-token", prior = response(307, "stale-token"))
        val retried = authenticator.authenticate(null, afterRedirect)
        assertThat(retried?.header("Authorization")).isEqualTo("Bearer fresh-token")
        assertThat(refreshes).isEqualTo(1)

        val secondUnauthorized = response(401, "fresh-token", prior = response(401, "stale-token"))
        assertThat(authenticator.authenticate(null, secondUnauthorized)).isNull()
        assertThat(refreshes).isEqualTo(1)
    }
}
