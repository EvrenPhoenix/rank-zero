package app.rankzero.core.data.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject

/** Adds the access token (refreshing first if we only have a refresh token, e.g. after app start). */
class AuthInterceptor @Inject constructor(private val session: SessionManager) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        if (req.url.encodedPath.contains("/v1/auth/")) return chain.proceed(req)
        val token = session.currentAccessToken() ?: runBlocking { session.refresh(null) }
        return chain.proceed(if (token != null) req.withToken(token) else req)
    }
}

/** On 401, refresh once and retry; give up if the retry also fails. */
class TokenAuthenticator @Inject constructor(private val session: SessionManager) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.url.encodedPath.contains("/v1/auth/")) return null
        if (priorAuthAttempts(response) >= 1) return null
        val stale = response.request.header("Authorization")?.removePrefix("Bearer ")
        val fresh = runBlocking { session.refresh(stale) } ?: return null
        return response.request.withToken(fresh)
    }
}

private fun priorAuthAttempts(response: Response): Int {
    var count = 0
    var prior = response.priorResponse
    while (prior != null) {
        if (prior.code == 401) count++
        prior = prior.priorResponse
    }
    return count
}

private fun Request.withToken(token: String) = newBuilder().header("Authorization", "Bearer $token").build()
