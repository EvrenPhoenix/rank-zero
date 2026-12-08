package app.rankzero.core.data.network

import retrofit2.http.GET

interface RankZeroApi {
    @GET("health")
    suspend fun health(): HealthDto

    @GET("v1/config")
    suspend fun config(): GameConfigDto
}

/** Supplied by the app module (from BuildConfig), so data has no build-type knowledge. */
data class ApiConfig(val baseUrl: String, val enableHttpLogging: Boolean)
