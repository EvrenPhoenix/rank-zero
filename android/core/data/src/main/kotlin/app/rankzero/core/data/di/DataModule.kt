package app.rankzero.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import app.rankzero.core.data.auth.AuthInterceptor
import app.rankzero.core.data.auth.KeystoreTokenStore
import app.rankzero.core.data.auth.TokenAuthenticator
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.database.ConfigDao
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.RankZeroDatabase
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.ApiConfig
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.repository.Clock
import app.rankzero.core.data.repository.SyncScheduler
import app.rankzero.core.data.repository.WriteTransaction
import app.rankzero.core.data.sync.WorkManagerSyncScheduler
import dagger.Binds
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
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true // tolerate new server fields: old app versions keep working
        explicitNulls = false // omit nulls (sync ops send only their own fields)
        encodeDefaults = true
    }

    private fun baseClient(config: ApiConfig) = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val cleanDevice = config.deviceName.filter { it.code in 0x20..0x7e }.trim().take(80)
            val req = if (cleanDevice.isNotEmpty() && chain.request().header("x-device-name") == null) {
                chain.request().newBuilder().header("x-device-name", cleanDevice).build()
            } else {
                chain.request()
            }
            chain.proceed(req)
        }
        .apply {
            if (config.enableHttpLogging) {
                // BASIC never logs headers or bodies, so tokens and health data stay out of logcat.
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }

    private fun retrofit(config: ApiConfig, client: OkHttpClient, json: Json) = Retrofit.Builder()
        .baseUrl(config.baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides
    @Singleton
    @Named("plain")
    fun plainClient(config: ApiConfig): OkHttpClient = baseClient(config).build()

    /**
     * Built from the plain client, so both share one connection pool and dispatcher: a token
     * refresh reuses the open connection instead of a second TLS handshake, with fewer threads.
     */
    @Provides
    @Singleton
    fun authedClient(@Named("plain") plain: OkHttpClient, auth: AuthInterceptor, authenticator: TokenAuthenticator): OkHttpClient =
        plain.newBuilder().addInterceptor(auth).authenticator(authenticator).build()

    @Provides
    @Singleton
    fun api(config: ApiConfig, client: OkHttpClient, json: Json): RankZeroApi = retrofit(config, client, json).create(RankZeroApi::class.java)

    @Provides
    @Singleton
    fun refreshApi(config: ApiConfig, @Named("plain") client: OkHttpClient, json: Json): AuthRefreshApi =
        retrofit(config, client, json).create(AuthRefreshApi::class.java)

    @Provides
    @Singleton
    fun sharedFiles(@ApplicationContext context: Context): SharedFiles = SharedFiles.of(context)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): RankZeroDatabase =
        Room.databaseBuilder(context, RankZeroDatabase::class.java, "rank-zero.db").build()

    @Provides fun configDao(db: RankZeroDatabase): ConfigDao = db.configDao()
    @Provides fun gameDao(db: RankZeroDatabase): GameDao = db.gameDao()
    @Provides fun writeTransaction(db: RankZeroDatabase): WriteTransaction = WriteTransaction { block -> db.withTransaction { block() } }
    @Provides fun clock(): Clock = Clock { System.currentTimeMillis() }
    @Provides @Singleton fun titleSeenPreferences(@ApplicationContext context: Context): app.rankzero.core.data.system.TitleSeenPreferences =
        app.rankzero.core.data.system.SharedPrefsTitleSeenStore(context)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindings {
    @Binds abstract fun tokenStore(impl: KeystoreTokenStore): TokenStore
    @Binds abstract fun syncScheduler(impl: WorkManagerSyncScheduler): SyncScheduler
    @Binds abstract fun appLockPreferences(impl: app.rankzero.core.data.system.AppLockStore): app.rankzero.core.data.system.AppLockPreferences
}
