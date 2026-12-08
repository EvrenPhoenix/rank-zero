package app.rankzero.core.data.di

import android.content.Context
import androidx.room.Room
import app.rankzero.core.data.database.ConfigDao
import app.rankzero.core.data.database.RankZeroDatabase
import app.rankzero.core.data.network.ApiConfig
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.repository.Clock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true // tolerate new server fields: old app versions keep working
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun okHttp(config: ApiConfig): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .apply {
            if (config.enableHttpLogging) {
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }
        .build()

    @Provides
    @Singleton
    fun api(config: ApiConfig, client: OkHttpClient, json: Json): RankZeroApi = Retrofit.Builder()
        .baseUrl(config.baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(RankZeroApi::class.java)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): RankZeroDatabase =
        Room.databaseBuilder(context, RankZeroDatabase::class.java, "rank-zero.db").build()

    @Provides
    fun configDao(db: RankZeroDatabase): ConfigDao = db.configDao()

    @Provides
    fun clock(): Clock = Clock { System.currentTimeMillis() }
}
