package app.rankzero.core.data.auth

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The account an access token was issued to: its `sub` claim, the same id `/v1/me` returns.
 * Read without checking the signature (only the server trusts tokens); null if it can't be read.
 */
internal fun accountOf(accessToken: String): String? = runCatching {
    val payload = accessToken.split('.')[1]
    val claims = Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8)).jsonObject
    claims["sub"]?.jsonPrimitive?.contentOrNull
}.getOrNull()
