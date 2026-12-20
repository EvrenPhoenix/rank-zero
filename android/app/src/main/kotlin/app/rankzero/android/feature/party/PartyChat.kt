package app.rankzero.android.feature.party

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.BackHeader
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.core.data.network.ChatMessageDto
import app.rankzero.core.data.network.ChatPageDto
import app.rankzero.core.data.repository.ChatEvent
import app.rankzero.core.data.repository.ChatRepository
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PartyRepository
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.isRefusal
import app.rankzero.core.data.repository.isTooFast
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.StatusDot
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemMenu
import app.rankzero.core.designsystem.component.SystemMenuItem
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.outline
import app.rankzero.core.designsystem.component.primaryFill
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.component.selectedFill
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Same as the server's limit (ADR-0014). */
const val CHAT_TEXT_MAX = 300
private val DEFAULT_SIGNALS = listOf("lets_go", "done_today", "you_got_this", "rest_day")

enum class SendState { SENT, SENDING, FAILED }

data class ChatItem(
    /** The server's id, or the phone's clientId while it is on its way. */
    val key: String,
    val userId: String,
    /** "text" or "signal" (body = signal id). */
    val kind: String,
    val body: String,
    val createdAt: Long,
    val state: SendState = SendState.SENT,
)

data class ChatMember(val username: String, val avatarId: String)

data class ChatUi(
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** "text" only when every member is 18+; otherwise signals only. */
    val mode: String = "signals",
    val signals: List<String> = DEFAULT_SIGNALS,
    /** Oldest first. */
    val items: List<ChatItem> = emptyList(),
    /** Set while older messages can be loaded. */
    val olderBefore: Long? = null,
    val members: Map<String, ChatMember> = emptyMap(),
    val myUserId: String? = null,
    val live: Boolean = false,
    val draft: String = "",
    val error: String? = null,
    @StringRes val notice: Int? = null,
    /** You left, were removed, or the party ended. */
    val gone: Boolean = false,
)

private fun ChatMessageDto.item() = ChatItem(id, userId, kind, body, createdAt)

/** Merges server messages in (by id), keeps what is still on its way, oldest first. */
private fun merge(items: List<ChatItem>, incoming: List<ChatMessageDto>, hidden: Set<String>): List<ChatItem> {
    val byKey = LinkedHashMap<String, ChatItem>()
    items.forEach { byKey[it.key] = it }
    incoming.forEach { byKey[it.id] = it.item() }
    return byKey.values.filter { it.userId !in hidden }.sortedWith(compareBy({ it.createdAt }, { it.key }))
}

@HiltViewModel
class PartyChatViewModel @Inject constructor(
    private val chat: ChatRepository,
    private val parties: PartyRepository,
    private val player: PlayerRepository,
    val gameData: GameData,
) : ViewModel() {
    private val _ui = MutableStateFlow(ChatUi())
    val ui = _ui.asStateFlow()

    /** Blocked during this visit; the server leaves them out from the next fetch on. */
    private val hidden = mutableSetOf<String>()

    init {
        reload()
    }

    fun reload() = viewModelScope.launch {
        _ui.update { it.copy(myUserId = player.cachedMe()?.userId) }
        refreshMembers()
        catchUp(first = true)
    }

    private suspend fun refreshMembers() {
        parties.party().onSuccess { p ->
            _ui.update { ui ->
                if (p == null) ui.copy(gone = true)
                // Former members stay known by name for their old messages.
                else ui.copy(members = ui.members + p.members.associate { it.userId to ChatMember(it.username, it.avatarId) })
            }
        }
    }

    private suspend fun catchUp(first: Boolean = false) {
        chat.page()
            .onSuccess { page -> _ui.update { it.withPage(page, setOlder = first || it.items.isEmpty()) } }
            .onFailure { e -> _ui.update { it.copy(loading = false, failed = it.items.isEmpty() && !e.isRefusal(), gone = it.gone || e.isRefusal()) } }
    }

    private fun ChatUi.withPage(page: ChatPageDto, setOlder: Boolean) = copy(
        loading = false,
        failed = false,
        mode = page.mode,
        signals = page.signals.ifEmpty { DEFAULT_SIGNALS },
        items = merge(if (page.mode == "text") items else items.filter { it.kind == "signal" }, page.messages, hidden),
        olderBefore = if (setOlder) page.nextBefore else olderBefore,
    )

    private var loadingOlder = false

    fun loadOlder() {
        if (loadingOlder) return
        val before = _ui.value.olderBefore ?: return
        loadingOlder = true
        viewModelScope.launch {
            try {
                chat.page(before).onSuccess { page ->
                    _ui.update { it.copy(items = merge(it.items, page.messages, hidden), olderBefore = page.nextBefore) }
                }
            } finally {
                loadingOlder = false
            }
        }
    }

    /** Collect while the chat is on screen: live messages, mode changes, reconnects. */
    suspend fun live() {
        chat.live().collect { e ->
            when (e) {
                ChatEvent.Connected -> {
                    _ui.update { it.copy(live = true) }
                    catchUp() // whatever was said while we weren't connected
                }
                ChatEvent.Disconnected -> _ui.update { it.copy(live = false) }
                is ChatEvent.Message -> onIncoming(e.message)
                is ChatEvent.Mode -> {
                    refreshMembers()
                    catchUp()
                }
                ChatEvent.PartyGone -> _ui.update { it.copy(live = false, gone = true) }
            }
        }
    }

    private suspend fun onIncoming(m: ChatMessageDto) {
        if (m.userId !in _ui.value.members) refreshMembers()
        _ui.update { ui ->
            // My own message coming back live replaces its copy still marked "sending".
            val echo = if (m.userId == ui.myUserId) ui.items.firstOrNull { it.state != SendState.SENT && it.kind == m.kind && it.body == m.body } else null
            ui.copy(items = merge(ui.items.filter { it !== echo }, listOf(m), hidden))
        }
    }

    fun onDraft(text: String) = _ui.update { it.copy(draft = text, error = null) }

    fun sendDraft() {
        val text = _ui.value.draft.trim()
        if (text.isEmpty() || text.codePointCount(0, text.length) > CHAT_TEXT_MAX) return
        _ui.update { it.copy(draft = "") }
        send(text = text)
    }

    fun sendSignal(id: String) = send(signal = id)

    fun retry(item: ChatItem) = if (item.kind == "signal") send(signal = item.body, clientId = item.key) else send(text = item.body, clientId = item.key)

    private fun send(text: String? = null, signal: String? = null, clientId: String = UUID.randomUUID().toString()) {
        val me = _ui.value.myUserId ?: return
        val pending = ChatItem(clientId, me, if (signal != null) "signal" else "text", signal ?: text!!, System.currentTimeMillis(), SendState.SENDING)
        _ui.update { it.copy(items = it.items.filter { i -> i.key != clientId } + pending, error = null, notice = null) }
        viewModelScope.launch {
            chat.send(clientId, text, signal)
                .onSuccess { m -> _ui.update { it.copy(items = merge(it.items.filter { i -> i.key != clientId }, listOf(m), hidden)) } }
                .onFailure { e ->
                    _ui.update { ui ->
                        if (e.isRefusal()) {
                            // Refused (a link, signals only, ...): take it back and keep the words for editing.
                            ui.copy(
                                items = ui.items.filter { it.key != clientId },
                                draft = if (text != null && ui.draft.isEmpty()) text else ui.draft,
                                error = e.userMessage(),
                            )
                        } else {
                            ui.copy(
                                items = ui.items.map { if (it.key == clientId) it.copy(state = SendState.FAILED) else it },
                                error = if (e.isTooFast()) e.userMessage() else null,
                            )
                        }
                    }
                }
        }
    }

    fun report(messageId: String, reason: String) = viewModelScope.launch {
        chat.report(messageId, reason)
            .onSuccess { _ui.update { it.copy(notice = R.string.chat_reported, error = null) } }
            .onFailure { e -> _ui.update { it.copy(error = e.userMessage()) } }
    }

    fun block(userId: String) = viewModelScope.launch {
        chat.block(userId)
            .onSuccess {
                hidden += userId
                _ui.update { ui -> ui.copy(items = ui.items.filter { it.userId != userId }, notice = R.string.chat_blocked, error = null) }
            }
            .onFailure { e -> _ui.update { it.copy(error = e.userMessage()) } }
    }
}

/** Party chat: live while open; signals for every party, free text only when all are 18+. */
@Composable
fun PartyChatScreen(onBack: () -> Unit, vm: PartyChatViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // The socket is open only while the screen is visible.
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.live() } }
    PartyChatContent(
        ui,
        avatarOf = { id ->
            val a = vm.gameData.avatars.firstOrNull { it.id == id } ?: vm.gameData.avatars.first()
            AvatarSpec(a.id, a.shape, a.palette, a.glyph)
        },
        onBack = onBack,
        onDraft = vm::onDraft,
        onSend = vm::sendDraft,
        onSignal = { vm.sendSignal(it) },
        onRetry = { vm.retry(it) },
        onOlder = { vm.loadOlder() },
        onReport = { id, reason -> vm.report(id, reason) },
        onBlock = { vm.block(it) },
        onReload = { vm.reload() },
    )
}

@Composable
internal fun PartyChatContent(
    ui: ChatUi,
    avatarOf: (String) -> AvatarSpec,
    onBack: () -> Unit,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onSignal: (String) -> Unit,
    onRetry: (ChatItem) -> Unit,
    onOlder: () -> Unit,
    onReport: (messageId: String, reason: String) -> Unit,
    onBlock: (userId: String) -> Unit,
    onReload: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var reporting by remember { mutableStateOf<ChatItem?>(null) }
    var blocking by remember { mutableStateOf<ChatItem?>(null) }
    val nameOf = @Composable { userId: String ->
        when {
            userId == ui.myUserId -> stringResource(R.string.chat_you)
            else -> ui.members[userId]?.username ?: stringResource(R.string.chat_former_member)
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Header(ui, onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ui.failed -> NoSignal(onReload, Modifier.padding(20.dp))
                ui.loading -> Loading(Modifier.padding(20.dp))
                else -> Messages(ui, avatarOf, nameOf, zone, onRetry, onOlder, onReport = { reporting = it }, onBlock = { blocking = it })
            }
        }
        if (ui.gone) {
            Text(
                stringResource(R.string.chat_party_gone),
                Modifier.padding(20.dp),
                color = RzColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else if (!ui.loading && !ui.failed) {
            Composer(ui, onDraft, onSend, onSignal)
        }
    }

    reporting?.let { item ->
        SystemDialog(
            onDismiss = { reporting = null },
            title = stringResource(R.string.chat_report_title),
            dismissLabel = stringResource(R.string.action_cancel),
        ) {
            // Each reason reports at once, like a settings row that opens something.
            Column {
                REASONS.forEachIndexed { index, (reason, label) ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Hairline))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { reporting = null; onReport(item.key, reason) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = RzColors.TextPrimary)
                        RzIconView(RzIcon.CHEVRON, RzColors.TextMuted, size = 18.dp)
                    }
                }
            }
        }
    }
    blocking?.let { item ->
        val name = nameOf(item.userId)
        SystemDialog(
            onDismiss = { blocking = null },
            text = stringResource(R.string.chat_block_confirm, name),
            confirmLabel = stringResource(R.string.chat_block, name),
            onConfirm = { blocking = null; onBlock(item.userId) },
            destructive = true,
            dismissLabel = stringResource(R.string.action_cancel),
        )
    }
}

private val REASONS = listOf(
    "harassment" to R.string.chat_reason_harassment,
    "spam" to R.string.chat_reason_spam,
    "inappropriate" to R.string.chat_reason_inappropriate,
    "other" to R.string.chat_reason_other,
)

@Composable
private fun Header(ui: ChatUi, onBack: () -> Unit) {
    BackHeader(stringResource(R.string.chat_title), onBack, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        if (!ui.gone && !ui.loading && !ui.failed) {
            SystemStatus(
                stringResource(if (ui.live) R.string.chat_live else R.string.chat_offline),
                if (ui.live) RzColors.Cyan else RzColors.TextFaint,
                pulsing = !ui.live,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Messages(
    ui: ChatUi,
    avatarOf: (String) -> AvatarSpec,
    nameOf: @Composable (String) -> String,
    zone: ZoneId,
    onRetry: (ChatItem) -> Unit,
    onOlder: () -> Unit,
    onReport: (ChatItem) -> Unit,
    onBlock: (ChatItem) -> Unit,
) {
    val newestFirst = ui.items.asReversed()
    LazyColumn(
        Modifier.fillMaxSize(),
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        // Few messages sit just above the composer, like any chat.
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
    ) {
        items(newestFirst.size, key = { newestFirst[it].key }) { i ->
            val item = newestFirst[i]
            val older = newestFirst.getOrNull(i + 1)
            Column {
                // Reverse layout: a day label sits above the first message of each day.
                if (older == null || day(older.createdAt, zone) != day(item.createdAt, zone)) DayLabel(item.createdAt, zone)
                MessageRow(item, mine = item.userId == ui.myUserId, name = nameOf(item.userId), avatar = ui.members[item.userId]?.let { avatarOf(it.avatarId) }, zone, onRetry, onReport, onBlock)
            }
        }
        if (ui.olderBefore != null) {
            item(key = "older") {
                TextButton(onClick = onOlder, Modifier.fillMaxWidth()) { Text(stringResource(R.string.chat_older), color = RzColors.SoftCyan) }
            }
        }
        item(key = "intro") {
            Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ui.mode != "text") Text(stringResource(R.string.chat_signals_only), color = RzColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.chat_hold_hint), color = RzColors.TextFaint, style = MaterialTheme.typography.bodySmall)
                if (ui.items.isEmpty()) {
                    Spacer(Modifier.padding(top = 8.dp))
                    Text(stringResource(R.string.chat_empty), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun DayLabel(createdAt: Long, zone: ZoneId) {
    Text(
        DAY.format(Instant.ofEpochMilli(createdAt).atZone(zone)),
        Modifier.fillMaxWidth().padding(bottom = 10.dp),
        color = RzColors.TextFaint,
        style = MaterialTheme.typography.labelSmall,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun MessageRow(
    item: ChatItem,
    mine: Boolean,
    name: String,
    avatar: AvatarSpec?,
    zone: ZoneId,
    onRetry: (ChatItem) -> Unit,
    onReport: (ChatItem) -> Unit,
    onBlock: (ChatItem) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val haptics = rememberSystemHaptics()
    val meta = when (item.state) {
        SendState.SENDING -> stringResource(R.string.chat_sending)
        SendState.FAILED -> stringResource(R.string.chat_failed)
        SendState.SENT -> if (mine) time(item.createdAt, zone) else "$name · ${time(item.createdAt, zone)}"
    }
    val retry = stringResource(R.string.a11y_retry)
    val reportOrBlock = stringResource(R.string.a11y_report_or_block)
    // Each message is one stop for a screen reader ("Mira · 10:42, Nice work"). A failed one of yours is
    // tapped to send again; holding someone else's offers report or block, and only those two are actions.
    val actions = when {
        item.state == SendState.FAILED -> Modifier.clickable(onClickLabel = retry, role = Role.Button) { onRetry(item) }
        !mine && item.state == SendState.SENT -> Modifier
            .pointerInput(Unit) { detectTapGestures(onLongPress = { haptics.tick(); menu = true }) }
            .semantics(mergeDescendants = true) { onLongClick(label = reportOrBlock) { menu = true; true } }
        else -> Modifier.semantics(mergeDescendants = true) {}
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine) {
            if (avatar != null) AvatarSigil(avatar, size = 32.dp) else Box(Modifier.size(32.dp).background(RzColors.PanelHigh, CircleShape))
            Spacer(Modifier.width(10.dp))
        }
        Column(actions, horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Text(meta, color = if (item.state == SendState.FAILED) RzColors.Danger else RzColors.TextFaint, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.padding(top = 4.dp))
            Box {
                if (item.kind == "signal") SignalBubble(item.body, mine) else TextBubble(item.body, mine)
                SystemMenu(expanded = menu, onDismiss = { menu = false }) {
                    SystemMenuItem(stringResource(R.string.chat_report), onClick = { menu = false; onReport(item) })
                    SystemMenuItem(stringResource(R.string.chat_block, name), onClick = { menu = false; onBlock(item) })
                }
            }
        }
    }
}

private val BubbleShape = RoundedCornerShape(14.dp)
private val ChipShape = RoundedCornerShape(12.dp)

@Composable
private fun TextBubble(text: String, mine: Boolean) {
    // Theirs: a raised surface with a quiet edge. Mine: a faint accent wash inside an accent edge.
    Text(
        text,
        Modifier
            .widthIn(max = 280.dp)
            .then(if (mine) Modifier.selectedFill(BubbleShape) else Modifier.background(RzColors.PanelHigh, BubbleShape).outline(BubbleShape, RzColors.Line))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        color = RzColors.TextPrimary,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun SignalBubble(signal: String, mine: Boolean) {
    val color = if (mine) RzColors.Cyan else RzColors.Azure
    Row(
        Modifier.selectedFill(ChipShape, color).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color, pulsing = false)
        Spacer(Modifier.width(8.dp))
        Text(signalText(signal), color = RzColors.TextPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Composer(ui: ChatUi, onDraft: (String) -> Unit, onSend: () -> Unit, onSignal: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val message = ui.error ?: ui.notice?.let { stringResource(it) }
        message?.let { Text(it, color = if (ui.error != null) RzColors.Danger else RzColors.SoftCyan, style = MaterialTheme.typography.bodySmall) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.signals.forEach { SignalChip(it) { onSignal(it) } }
        }
        if (ui.mode == "text") {
            val count = ui.draft.codePointCount(0, ui.draft.length)
            val over = count > CHAT_TEXT_MAX
            Row(verticalAlignment = Alignment.CenterVertically) {
                RzTextField(
                    ui.draft,
                    onDraft,
                    stringResource(R.string.chat_field),
                    Modifier.weight(1f),
                    singleLine = false,
                    isError = over,
                    supportingText = when {
                        over -> stringResource(R.string.chat_too_long, CHAT_TEXT_MAX)
                        count > CHAT_TEXT_MAX - 50 -> stringResource(R.string.chat_count, count, CHAT_TEXT_MAX)
                        else -> null
                    },
                )
                Spacer(Modifier.width(10.dp))
                SendButton(enabled = ui.draft.isNotBlank() && !over, onSend)
            }
        }
    }
}

/** A solid accent button with an up arrow; a quiet outline until there's something to send. */
@Composable
private fun SendButton(enabled: Boolean, onSend: () -> Unit) {
    val label = stringResource(R.string.chat_send)
    Box(
        Modifier
            .size(52.dp)
            .then(if (enabled) Modifier.primaryFill(ChipShape) else Modifier.outline(ChipShape))
            .clip(ChipShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onSend)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RzIconView(RzIcon.SEND, if (enabled) RzColors.OnAccent else RzColors.TextFaint, size = 22.dp)
    }
}

@Composable
private fun SignalChip(signal: String, onClick: () -> Unit) {
    val haptics = rememberSystemHaptics()
    Box(
        Modifier
            .defaultMinSize(minHeight = 44.dp)
            .outline(ChipShape)
            .clip(ChipShape)
            .clickable(role = Role.Button) {
                haptics.tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(signalText(signal), color = RzColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun signalText(id: String): String = stringResource(
    when (id) {
        "lets_go" -> R.string.chat_signal_lets_go
        "done_today" -> R.string.chat_signal_done_today
        "you_got_this" -> R.string.chat_signal_you_got_this
        "rest_day" -> R.string.chat_signal_rest_day
        else -> R.string.chat_signal_lets_go // a newer server signal this app doesn't know yet
    },
)

private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")

private fun time(ms: Long, zone: ZoneId) = TIME.format(Instant.ofEpochMilli(ms).atZone(zone))
private fun day(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
