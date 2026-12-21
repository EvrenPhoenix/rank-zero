package app.rankzero.core.data.network

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface RankZeroApi {
    @GET("health") suspend fun health(): HealthDto
    @GET("v1/config") suspend fun config(): GameConfigDto

    // passwordless auth (no access token needed)
    @GET("v1/auth/username-available") suspend fun checkUsernameAvailable(@Query("username") username: String): UsernameAvailabilityDto
    @POST("v1/auth/register/start") suspend fun registerStart(@Body body: RegisterStartRequest): ChallengeOptionsDto
    @POST("v1/auth/register/finish") suspend fun registerFinish(@Body body: PasskeyCredentialFinishRequest): AuthResultWithRecoveryDto
    @POST("v1/auth/login/start") suspend fun loginStart(@Body body: LoginStartRequest = LoginStartRequest()): ChallengeOptionsDto
    @POST("v1/auth/login/finish") suspend fun loginFinish(@Body body: LoginFinishRequest): TokenPairDto
    @POST("v1/auth/recover/start") suspend fun recoverStart(@Body body: RecoverStartRequest): RecoveryChallengeDto
    @POST("v1/auth/recover/finish") suspend fun recoverFinish(@Body body: PasskeyCredentialFinishRequest): AuthResultWithRecoveryDto
    @POST("v1/auth/logout") suspend fun logout(@Body body: RefreshRequest)

    // signed in
    @GET("v1/me") suspend fun me(): MeDto
    @PUT("v1/me/profile") suspend fun saveProfile(@Body body: ProfileRequest): ProfileDto
    @PUT("v1/me/settings") suspend fun saveSettings(@Body body: SettingsRequest): SettingsDto
    @PUT("v1/me/timezone") suspend fun saveTimezone(@Body body: TimezoneRequest): TimezoneResponse
    @POST("v1/awakening") suspend fun awakening(@Body body: AwakeningRequest): AwakeningResultDto
    @GET("v1/status") suspend fun status(): StatusDto
    @GET("v1/quests") suspend fun quests(): QuestsDto
    @POST("v1/sync") suspend fun sync(@Body body: SyncRequest): SyncResponseDto
    @GET("v1/titles") suspend fun titles(): TitlesDto
    @PUT("v1/me/title") suspend fun equipTitle(@Body body: EquipTitleRequest): EquipTitleResponse
    @PUT("v1/me/ai-tuning") suspend fun setAiTuning(@Body body: AiTuningRequest): AiTuningResponse
    @PUT("v1/me/ai-personal") suspend fun setAiPersonal(@Body body: AiTuningRequest): AiPersonalResponse

    // account & security (passkeys, fresh re-auth, sessions, recovery key)
    @POST("v1/me/reauth/start") suspend fun reauthStart(): ChallengeOptionsDto
    @POST("v1/me/reauth/finish") suspend fun reauthFinish(@Body body: ReauthFinishRequest): ReauthGrantDto
    @PUT("v1/me/username") suspend fun changeUsername(@Body body: ChangeUsernameRequest): ChangeUsernameResponse
    @GET("v1/me/passkeys") suspend fun passkeys(): List<PasskeyInfoDto>
    @POST("v1/me/passkeys/start") suspend fun addPasskeyStart(@Body body: ReauthTokenRequest): ChallengeOptionsDto
    @POST("v1/me/passkeys/finish") suspend fun addPasskeyFinish(@Body body: PasskeyCredentialFinishRequest): PasskeyInfoDto
    @DELETE("v1/me/passkeys/{id}") suspend fun removePasskey(@Path("id") id: String, @Header("x-reauth-token") reauthToken: String)
    @GET("v1/me/sessions") suspend fun sessions(): List<ActiveSessionDto>
    @DELETE("v1/me/sessions/{sessionId}") suspend fun revokeSession(@Path("sessionId") sessionId: String)
    @POST("v1/me/sessions/revoke-others") suspend fun revokeOtherSessions(): RevokeOthersResponse
    @GET("v1/me/recovery-key/status") suspend fun recoveryKeyStatus(): RecoveryKeyStatusDto
    @POST("v1/me/recovery-key/confirm") suspend fun confirmRecoveryKey(): ConfirmRecoveryKeyResponse
    @POST("v1/me/recovery-key/regenerate") suspend fun regenerateRecoveryKey(@Body body: ReauthTokenRequest): RegenerateRecoveryKeyResponse

    @GET("v1/me/export") suspend fun export(): ResponseBody
    @DELETE("v1/me") suspend fun deleteAccount(@Header("x-reauth-token") reauthToken: String)

    // party (ADR-0014)
    @GET("v1/party") suspend fun party(): PartyResponse
    @POST("v1/party") suspend fun createParty(): PartyResponse
    @POST("v1/party/join") suspend fun joinParty(@Body body: JoinPartyRequest): PartyResponse
    @POST("v1/party/leave") suspend fun leaveParty()
    @POST("v1/party/invite") suspend fun renewInvite(): PartyResponse
    @DELETE("v1/party/members/{userId}") suspend fun removeMember(@Path("userId") userId: String): PartyResponse
    @POST("v1/party/match") suspend fun findMatch(): MatchResultDto
    @DELETE("v1/party/match") suspend fun stopMatch()
    @GET("v1/party/chat") suspend fun chat(@Query("before") before: Long? = null): ChatPageDto
    @POST("v1/party/chat") suspend fun sendChat(@Body body: SendChatRequest): SendChatResponse
    @POST("v1/party/chat/{id}/report") suspend fun reportMessage(@Path("id") id: String, @Body body: ReportRequest)
    @PUT("v1/blocks/{userId}") suspend fun block(@Path("userId") userId: String)
}

/** Refresh lives on its own client (no auth interceptor / authenticator) to avoid loops. */
interface AuthRefreshApi {
    @POST("v1/auth/refresh") suspend fun refresh(@Body body: RefreshRequest): TokenPairDto
}

/** Supplied by the app module (from BuildConfig), so data has no build-type knowledge. */
data class ApiConfig(
    val baseUrl: String,
    val enableHttpLogging: Boolean,
    val deviceName: String = "Android device",
)
