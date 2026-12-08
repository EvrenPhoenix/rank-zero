package app.rankzero.android.di

import app.rankzero.android.BuildConfig
import app.rankzero.core.data.network.ApiConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun apiConfig(): ApiConfig = ApiConfig(baseUrl = BuildConfig.API_BASE_URL, enableHttpLogging = BuildConfig.DEBUG)
}
