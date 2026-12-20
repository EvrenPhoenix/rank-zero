package app.rankzero.core.data.network

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface RankZeroApi {
    @GET("health") suspend fun health(): HealthDto
    @GET("v1/config") suspend fun config(): GameConfigDto

    // auth (no access token needed)
    @GET("v1/auth/username-available") suspend fun checkUsernameAvailable(@Query("username") username: String): UsernameAvailabilityDto
    @POST("v1/auth/register") suspend fun registerWithPassword(@Body body: RegisterPasswordRequest): TokenPairDto
    @POST("v1/auth/login") suspend fun loginWithPassword(@Body body: LoginPasswordRequest): TokenPairDto
    @POST("v1/auth/reset-password") suspend fun resetAccountPassword(@Body body: ResetPasswordRequest): ResetPasswordResponse
    // Temporarily disabled server-side; kept for future reinstatement.
    @POST("v1/auth/google") suspend fun signInWithGoogle(@Body body: GoogleSignInRequest): TokenPairDto
    @POST("v1/auth/magic-link") suspend fun requestMagicLink(@Body body: MagicLinkRequest): MagicLinkResponse
    @POST("v1/auth/magic-link/verify") suspend fun verifyMagicLink(@Body body: MagicVerifyRequest): TokenPairDto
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
    @POST("v1/me/password") suspend fun changeAccountPassword(@Body body: ChangeAccountPasswordRequest): TokenPairDto
    @POST("v1/me/ownership-password") suspend fun changeOwnershipPassword(@Body body: ChangeOwnershipPasswordRequest): TokenPairDto
    @GET("v1/me/export") suspend fun export(): ResponseBody
    @POST("v1/me/delete") suspend fun deleteAccountWithPassword(@Body body: DeleteAccountRequest)
    @DELETE("v1/me") suspend fun deleteAccount()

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
data class ApiConfig(val baseUrl: String, val enableHttpLogging: Boolean)
