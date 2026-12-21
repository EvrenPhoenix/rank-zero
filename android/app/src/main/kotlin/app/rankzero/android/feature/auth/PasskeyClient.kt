package app.rankzero.android.feature.auth

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

sealed interface PasskeyOutcome {
    data class Success(val responseJson: JsonObject) : PasskeyOutcome
    data object Cancelled : PasskeyOutcome
    data class Failure(val message: String) : PasskeyOutcome
}

/** Abstraction around Android Credential Manager passkey APIs so ViewModels stay cleanly unit-testable. */
interface PasskeyClient {
    suspend fun createPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome
    suspend fun getPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome
}

class CredentialManagerPasskeyClient(
    private val json: Json = Json { ignoreUnknownKeys = true },
) : PasskeyClient {
    override suspend fun createPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome {
        return try {
            val manager = CredentialManager.create(context)
            val request = CreatePublicKeyCredentialRequest(requestJson = optionsJson.toString())
            val result = manager.createCredential(context = context, request = request)
            val created = result as? CreatePublicKeyCredentialResponse
                ?: return PasskeyOutcome.Failure("We couldn't create a passkey on this device. Please try again.")
            PasskeyOutcome.Success(json.parseToJsonElement(created.registrationResponseJson).jsonObject)
        } catch (e: CancellationException) {
            throw e
        } catch (_: CreateCredentialCancellationException) {
            PasskeyOutcome.Cancelled
        } catch (_: CreateCredentialUnsupportedException) {
            PasskeyOutcome.Failure("Passkeys aren't supported on this version of Android.")
        } catch (_: CreateCredentialProviderConfigurationException) {
            PasskeyOutcome.Failure("No passkey provider is available. Please enable Google Password Manager or another passkey provider in your device settings.")
        } catch (_: CreatePublicKeyCredentialDomException) {
            PasskeyOutcome.Failure("Passkey setup could not be completed. Please check your connection and try again.")
        } catch (_: CreateCredentialException) {
            PasskeyOutcome.Failure("We couldn't finish creating your passkey. Please try again.")
        } catch (_: Exception) {
            PasskeyOutcome.Failure("Something went wrong while setting up your passkey. Please try again.")
        }
    }

    override suspend fun getPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome {
        return try {
            val manager = CredentialManager.create(context)
            val option = GetPublicKeyCredentialOption(requestJson = optionsJson.toString())
            val request = GetCredentialRequest(listOf(option))
            val result = manager.getCredential(context = context, request = request)
            val cred = result.credential as? PublicKeyCredential
                ?: return PasskeyOutcome.Failure("We couldn't read that passkey. Please try again.")
            PasskeyOutcome.Success(json.parseToJsonElement(cred.authenticationResponseJson).jsonObject)
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialCancellationException) {
            PasskeyOutcome.Cancelled
        } catch (_: NoCredentialException) {
            PasskeyOutcome.Failure("No passkey was found for Rank Zero on this device. You can use another device or recover your account.")
        } catch (_: GetCredentialUnsupportedException) {
            PasskeyOutcome.Failure("Passkeys aren't supported on this version of Android.")
        } catch (_: GetCredentialProviderConfigurationException) {
            PasskeyOutcome.Failure("No passkey provider is available. Please enable a passkey provider in your device settings.")
        } catch (_: GetPublicKeyCredentialDomException) {
            PasskeyOutcome.Failure("Passkey verification couldn't be completed. Please try again.")
        } catch (_: GetCredentialException) {
            PasskeyOutcome.Failure("We couldn't sign you in with that passkey. Please try again.")
        } catch (_: Exception) {
            PasskeyOutcome.Failure("Something went wrong while checking your passkey. Please try again.")
        }
    }
}
