package app.rankzero.core.data.auth

import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.RefreshRequest
import app.rankzero.core.data.network.TokenPairDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

enum class SessionState { UNKNOWN, SIGNED_OUT, SIGNED_IN }

/**
 * Access token in memory only; refresh token encrypted at rest. Refreshes are
 * serialized (refresh tokens are single-use on the server).
 */
@Singleton
class SessionManager @Inject constructor(
    private val store: TokenStore,
    private val refreshApi: AuthRefreshApi,
) {
    private val mutex = Mutex()
    @Volatile private var accessToken: String? = null
    private val _state = MutableStateFlow(SessionState.UNKNOWN)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    fun currentAccessToken(): String? = accessToken

    suspend fun restore() {
        _state.value = if (store.readRefreshToken() != null) SessionState.SIGNED_IN else SessionState.SIGNED_OUT
    }

    /** Whether a Challenger is signed in on this phone; a background job reads it from storage first. */
    suspend fun signedIn(): Boolean {
        if (_state.value == SessionState.UNKNOWN) restore()
        return _state.value == SessionState.SIGNED_IN
    }

    suspend fun onSignedIn(tokens: TokenPairDto) = mutex.withLock {
        accessToken = tokens.accessToken
        store.writeRefreshToken(tokens.refreshToken)
        _state.value = SessionState.SIGNED_IN
    }

    /** Returns a fresh access token, or null if the session is over (then state = SIGNED_OUT). */
    suspend fun refresh(staleToken: String?): String? = mutex.withLock {
        accessToken?.let { if (it != staleToken) return it } // someone already refreshed
        val refresh = store.readRefreshToken() ?: return signOutLocked()
        try {
            val t = refreshApi.refresh(RefreshRequest(refresh))
            accessToken = t.accessToken
            store.writeRefreshToken(t.refreshToken)
            t.accessToken
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) signOutLocked() else null
        } catch (_: Exception) {
            null // offline: keep the session, try later
        }
    }

    suspend fun refreshToken(): String? = store.readRefreshToken()

    suspend fun signOut() = mutex.withLock { signOutLocked() }

    private suspend fun signOutLocked(): String? {
        accessToken = null
        store.writeRefreshToken(null)
        _state.value = SessionState.SIGNED_OUT
        return null
    }
}
