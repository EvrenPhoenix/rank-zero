package app.rankzero.core.data.repository

import android.content.Context
import app.rankzero.core.domain.game.GameConfig
import app.rankzero.core.domain.game.GameEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class AvatarDef(val id: String, val shape: String, val palette: List<String>, val glyph: String)

@Serializable
private data class AvatarsFile(val avatars: List<AvatarDef>)

private val avatarsJson = Json { ignoreUnknownKeys = true }

/**
 * Game config bundled as assets from shared/game-config (same files as the
 * backend), so the engine works offline from the first launch.
 */
@Singleton
class GameData(read: (String) -> String) {
    @Inject constructor(@ApplicationContext context: Context) : this({ name -> context.assets.open("game-config/$name").bufferedReader().use { it.readText() } })

    val config: GameConfig = GameConfig.fromJson(read("ladders.json"), read("rules.json"), read("progression.json"))
    val engine = GameEngine(config)
    val avatars: List<AvatarDef> = avatarsJson.decodeFromString(AvatarsFile.serializer(), read("avatars.json")).avatars
}
