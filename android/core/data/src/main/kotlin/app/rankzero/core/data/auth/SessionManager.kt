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
 * Access token in memory only; refresh token encrypted at rest via Android Keystore.
 * Refreshes are serialised (refresh tokens are single-use on the server).
 *
 * [pendingRecoveryKey] holds a newly issued or regenerated 32-character recovery key in memory
 * ONLY until the user saves and confirms it. It is never written to disk, logs, or backups.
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

    private val _pendingRecoveryKey = MutableStateFlow<String?>(null)
    val pendingRecoveryKey: StateFlow<String?> = _pendingRecoveryKey.asStateFlow()

    private val _pendingRecoveryIsOnboarding = MutableStateFlow(false)
    val pendingRecoveryIsOnboarding: StateFlow<Boolean> = _pendingRecoveryIsOnboarding.asStateFlow()

    fun currentAccessToken(): String? = accessToken

    fun presentRecoveryKey(formattedKey: String, isOnboarding: Boolean) {
        _pendingRecoveryIsOnboarding.value = isOnboarding
        _pendingRecoveryKey.value = formattedKey
    }

    fun clearPendingRecoveryKey() {
        _pendingRecoveryKey.value = null
        _pendingRecoveryIsOnboarding.value = false
    }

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
        _pendingRecoveryKey.value = null
        _pendingRecoveryIsOnboarding.value = false
        store.writeRefreshToken(null)
        _state.value = SessionState.SIGNED_OUT
        return null
    }
}
