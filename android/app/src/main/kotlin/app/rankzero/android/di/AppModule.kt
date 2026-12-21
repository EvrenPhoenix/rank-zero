package app.rankzero.android.di

import android.os.Build
import app.rankzero.android.BuildConfig
import app.rankzero.android.feature.auth.CredentialManagerPasskeyClient
import app.rankzero.android.feature.auth.PasskeyClient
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
    fun apiConfig(): ApiConfig {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        val deviceName = when {
            model.isBlank() -> "Android device"
            manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true) -> "$manufacturer $model"
            else -> model
        }.take(80)
        return ApiConfig(
            baseUrl = BuildConfig.API_BASE_URL,
            enableHttpLogging = BuildConfig.DEBUG,
            deviceName = deviceName,
        )
    }

    @Provides
    @Singleton
    fun passkeyClient(): PasskeyClient = CredentialManagerPasskeyClient()
}
