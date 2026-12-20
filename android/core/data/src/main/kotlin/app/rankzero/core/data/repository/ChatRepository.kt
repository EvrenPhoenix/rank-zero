package app.rankzero.core.data.repository

import app.rankzero.core.data.network.ApiConfig
import app.rankzero.core.data.network.ChatMessageDto
import app.rankzero.core.data.network.ChatPageDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.ReportRequest
import app.rankzero.core.data.network.SendChatRequest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.HttpException

/** The server refused the request (4xx other than "too fast"): sending it again won't help. */
fun Throwable.isRefusal(): Boolean = this is HttpException && code() in 400..499 && code() != 429

/** 429: too many messages too quickly; worth trying again a little later. */
fun Throwable.isTooFast(): Boolean = this is HttpException && code() == 429

/** What the live chat socket tells the screen. */
sealed interface ChatEvent {
    data object Connected : ChatEvent
    data class Message(val message: ChatMessageDto) : ChatEvent
    data class Mode(val mode: String) : ChatEvent
    /** The socket dropped; it will be retried. */
    data object Disconnected : ChatEvent
    /** You left or were removed (4001), or the party ended (4002): stop. */
    data object PartyGone : ChatEvent
}

/**
 * Party chat (ADR-0014). Online only, like the party itself: history and sending go
 * over REST, new messages arrive on a WebSocket while the chat is open.
 */
@Singleton
class ChatRepository @Inject constructor(
    private val api: RankZeroApi,
    client: OkHttpClient,
    private val config: ApiConfig,
    private val json: Json,
) {
    // The authed client (token + refresh on 401 also cover the upgrade), without the REST read timeout.
    private val socketClient = client.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build()

    suspend fun page(before: Long? = null): Result<ChatPageDto> = runCatchingIo { api.chat(before) }

    /** Safe to retry with the same [clientId]: the server stores it once. */
    suspend fun send(clientId: String, text: String? = null, signal: String? = null): Result<ChatMessageDto> =
        runCatchingIo { api.sendChat(SendChatRequest(clientId, text, signal)).message }

    suspend fun report(messageId: String, reason: String): Result<Unit> =
        runCatchingIo { api.reportMessage(messageId, ReportRequest(reason)) }

    suspend fun block(userId: String): Result<Unit> = runCatchingIo { api.block(userId) }

    /**
     * Live events while collected. Reconnects after a drop (2 s doubling to 30 s) and
     * keeps the socket alive with a ping every 25 s; stops for good once the party is gone.
     */
    fun live(): Flow<ChatEvent> = callbackFlow {
        val url = config.baseUrl.trimEnd('/') + "/v1/party/chat/ws"
        val socket = java.util.concurrent.atomic.AtomicReference<WebSocket?>(null)
        val job = launch {
            var backoff = 2_000L
            while (isActive) {
                val closed = CompletableDeferred<SocketEnd>()
                var pinger: kotlinx.coroutines.Job? = null
                val current = socketClient.newWebSocket(
                    Request.Builder().url(url).build(),
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            backoff = 2_000L
                            trySend(ChatEvent.Connected)
                            pinger?.cancel()
                            pinger = launch {
                                while (isActive) {
                                    delay(25_000)
                                    webSocket.send("ping")
                                }
                            }
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            parse(text)?.let { trySend(it) }
                        }

                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(1000, null)
                            closed.complete(if (code == 4001 || code == 4002) SocketEnd.PARTY_GONE else SocketEnd.RETRY)
                        }

                        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                            closed.complete(if (code == 4001 || code == 4002) SocketEnd.PARTY_GONE else SocketEnd.RETRY)
                        }

                        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                            val code = response?.code
                            val end = when (code) {
                                404 -> SocketEnd.PARTY_GONE
                                401, 403 -> SocketEnd.STOP
                                else -> SocketEnd.RETRY
                            }
                            closed.complete(end)
                        }
                    },
                )
                socket.set(current)
                val end = closed.await()
                pinger?.cancel()
                current.cancel()
                when (end) {
                    SocketEnd.PARTY_GONE -> {
                        trySend(ChatEvent.PartyGone)
                        break
                    }
                    SocketEnd.STOP -> {
                        trySend(ChatEvent.Disconnected)
                        break
                    }
                    SocketEnd.RETRY -> {
                        trySend(ChatEvent.Disconnected)
                        delay(backoff)
                        backoff = (backoff * 2).coerceAtMost(30_000L)
                    }
                }
            }
        }
        awaitClose {
            job.cancel()
            socket.get()?.close(1000, null)
            socket.get()?.cancel()
        }
    }

    private enum class SocketEnd { RETRY, STOP, PARTY_GONE }

    private fun parse(text: String): ChatEvent? = runCatching {
        val o: JsonObject = json.parseToJsonElement(text).jsonObject
        when (o["type"]?.jsonPrimitive?.content) {
            "message" -> ChatEvent.Message(json.decodeFromJsonElement<ChatMessageDto>(o["message"]!!))
            "mode" -> ChatEvent.Mode(o["mode"]!!.jsonPrimitive.content)
            else -> null
        }
    }.getOrNull() // "pong" and anything unknown
}
