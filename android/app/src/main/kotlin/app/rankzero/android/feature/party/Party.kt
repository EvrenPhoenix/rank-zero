package app.rankzero.android.feature.party

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.feature.share.ShareCardData
import app.rankzero.android.feature.share.ShareCardDialog
import app.rankzero.android.ui.Freshness
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.OnReturn
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.MatchResultDto
import app.rankzero.core.data.network.PartyDto
import app.rankzero.core.data.network.PartyMemberDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PartyRepository
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.isRefusal
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemMenu
import app.rankzero.core.designsystem.component.SystemMenuItem
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PartyUi(
    /** Nothing fetched yet. */
    val loading: Boolean = true,
    /** The last fetch failed and there is nothing to show. */
    val failed: Boolean = false,
    val party: PartyDto? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val myUserId: String? = null,
    /** Set while waiting for a match (no party yet). */
    val matchingSince: String? = null,
)

@HiltViewModel
class PartyViewModel @Inject constructor(
    private val parties: PartyRepository,
    private val player: PlayerRepository,
    val gameData: GameData,
) : ViewModel() {
    private val _ui = MutableStateFlow(PartyUi())
    val ui = _ui.asStateFlow()

    private val freshness = Freshness()

    /** Opening Party or coming back to it: load again when the data may be old, and always while looking for a match. */
    fun refreshIfStale() {
        if (freshness.stale() || _ui.value.matchingSince != null) refresh()
    }

    fun refresh() = viewModelScope.launch {
        val me = player.cachedMe()?.userId
        parties.state()
            .onSuccess { s ->
                freshness.loaded()
                _ui.update { it.copy(loading = false, failed = false, party = s.party, matchingSince = s.matchingSince, myUserId = me) }
                // Still waiting: look again (someone may have started looking since).
                if (s.party == null && s.matchingSince != null) parties.findMatch().onSuccess(::onMatch)
            }
            .onFailure { _ui.update { it.copy(loading = false, failed = it.party == null, myUserId = me) } }
    }

    private fun onMatch(r: MatchResultDto) = _ui.update { it.copy(party = r.party ?: it.party, matchingSince = r.waitingSince) }

    fun findMatch() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = parties.findMatch()
            r.onSuccess(::onMatch)
            _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
            reloadIfRefused(r)
        }
    }

    fun stopMatch() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = parties.stopMatch()
            _ui.update { it.copy(busy = false, matchingSince = if (r.isSuccess) null else it.matchingSince, error = r.exceptionOrNull()?.userMessage()) }
        }
    }

    private fun act(block: suspend () -> Result<PartyDto?>) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = block()
            _ui.update {
                val nextParty = r.getOrElse { _ -> it.party }
                it.copy(
                    busy = false,
                    party = nextParty,
                    matchingSince = if (r.isSuccess && nextParty != null) null else it.matchingSince,
                    error = r.exceptionOrNull()?.userMessage(),
                )
            }
            reloadIfRefused(r)
        }
    }

    /**
     * The server said no (removed from the party, joined one on another phone, the code was renewed):
     * what's on screen is out of date, so load the party again. The refusal's message stays shown.
     */
    private fun reloadIfRefused(r: Result<*>) {
        if (r.exceptionOrNull()?.isRefusal() == true) refresh()
    }

    fun create() = act { parties.create() }
    fun join(code: String) = act { parties.join(code) }
    fun renewInvite() = act { parties.renewInvite() }
    fun remove(userId: String) = act { parties.remove(userId) }
    fun leave() = act { parties.leave().map { null } }
}

/** The Party tab: your party's weekly Rift, its members and the invite, or how to start one. */
@Composable
fun PartyScreen(onOpenChat: () -> Unit = {}, vm: PartyViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshIfStale() }
    OnReturn(vm::refreshIfStale)
    val shareText = ui.party?.inviteCode?.let { stringResource(R.string.party_share_text, it) }
    PartyContent(
        ui,
        avatarOf = { id ->
            val a = vm.gameData.avatars.firstOrNull { it.id == id } ?: vm.gameData.avatars.first()
            AvatarSpec(a.id, a.shape, a.palette, a.glyph)
        },
        onRetry = { vm.refresh() },
        onCreate = vm::create,
        onJoin = { vm.join(it) },
        onFindMatch = { vm.findMatch() },
        onStopMatch = { vm.stopMatch() },
        onShare = {
            shareText?.let { text ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                runCatching { context.startActivity(Intent.createChooser(send, null)) }
            }
        },
        onRenew = vm::renewInvite,
        onRemove = { vm.remove(it) },
        onLeave = vm::leave,
        onOpenChat = onOpenChat,
    )
}

@Composable
internal fun PartyContent(
    ui: PartyUi,
    avatarOf: (String) -> AvatarSpec,
    onRetry: () -> Unit,
    onCreate: () -> Unit,
    onJoin: (String) -> Unit,
    onFindMatch: () -> Unit,
    onStopMatch: () -> Unit,
    onShare: () -> Unit,
    onRenew: () -> Unit,
    onRemove: (String) -> Unit,
    onLeave: () -> Unit,
    onOpenChat: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(term("party"))
        val party = ui.party
        when {
            party != null -> InParty(party, ui, avatarOf, onShare, onRenew, onRemove, onLeave, onOpenChat)
            ui.failed -> NoSignal(onRetry)
            ui.loading -> Loading()
            else -> NoParty(ui.busy, ui.matchingSince != null, onCreate, onJoin, onFindMatch, onStopMatch)
        }
        ui.error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun NoParty(
    busy: Boolean,
    matching: Boolean,
    onCreate: () -> Unit,
    onJoin: (String) -> Unit,
    onFindMatch: () -> Unit,
    onStopMatch: () -> Unit,
) {
    // While a search runs it is the one thing going on, so it comes first.
    if (matching) FindWindow(busy, matching = true, onFindMatch, onStopMatch)
    SystemWindow(label = stringResource(R.string.party_friends_label), emphasis = !matching) {
        Text(stringResource(R.string.party_intro, term("rift")), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
        GlowButton(stringResource(R.string.party_create), onCreate, Modifier.fillMaxWidth().padding(top = 4.dp), enabled = !busy, loading = busy)
    }
    var code by rememberSaveable { mutableStateOf("") }
    val canJoin = !busy && code.length == INVITE_CODE_LENGTH
    SystemWindow(label = stringResource(R.string.party_join_label)) {
        RzTextField(
            code,
            { code = cleanInviteCode(it) },
            stringResource(R.string.party_code_field),
            Modifier.fillMaxWidth(),
            supportingText = stringResource(R.string.party_code_hint, code.length, INVITE_CODE_LENGTH),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { if (canJoin) onJoin(code) }),
        )
        LineButton(stringResource(R.string.party_join), { onJoin(code) }, Modifier.fillMaxWidth(), enabled = canJoin)
    }
    if (!matching) FindWindow(busy, matching = false, onFindMatch, onStopMatch)
}

/** Invite codes are 8 letters and digits (ADR-0014). */
internal const val INVITE_CODE_LENGTH = 8

private val CODE_IN_TEXT = Regex("""(?<![A-Za-z0-9])([A-Za-z0-9]{4})[ -]?([A-Za-z0-9]{4})(?![A-Za-z0-9])""")

/**
 * What people type or paste ("abcd-efgh", "ABCD EFGH") becomes the bare code, at most 8 symbols.
 * A pasted invite message ("… Code: ABCDEFGH") gives its last code-shaped word.
 */
internal fun cleanInviteCode(input: String): String {
    val bare = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
    if (bare.length <= INVITE_CODE_LENGTH) return bare
    val found = CODE_IN_TEXT.findAll(input).lastOrNull() ?: return bare.take(INVITE_CODE_LENGTH)
    return (found.groupValues[1] + found.groupValues[2]).uppercase()
}

/** Strangers (ADR-0014): 18+ only, signals only. The server checks the age. */
@Composable
private fun FindWindow(busy: Boolean, matching: Boolean, onFindMatch: () -> Unit, onStopMatch: () -> Unit) {
    SystemWindow(label = stringResource(R.string.party_find_label), emphasis = matching) {
        if (matching) {
            SystemStatus(stringResource(R.string.party_finding_status), RzColors.Cyan, pulsing = true)
            Text(stringResource(R.string.party_finding), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
            LineButton(stringResource(R.string.party_find_stop), onStopMatch, Modifier.fillMaxWidth(), enabled = !busy)
        } else {
            Text(stringResource(R.string.party_find_intro), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
            LineButton(stringResource(R.string.party_find), onFindMatch, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }
}

@Composable
private fun InParty(
    party: PartyDto,
    ui: PartyUi,
    avatarOf: (String) -> AvatarSpec,
    onShare: () -> Unit,
    onRenew: () -> Unit,
    onRemove: (String) -> Unit,
    onLeave: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val iLead = party.members.any { it.userId == ui.myUserId && it.role == "leader" }
    val me = party.members.firstOrNull { it.userId == ui.myUserId }
    var sharing by remember { mutableStateOf(false) }
    RiftWindow(party, onShare = if (me != null) ({ sharing = true }) else null)
    if (sharing && me != null) {
        // Only your own card: the others' names and numbers stay in the party.
        ShareCardDialog(
            ShareCardData(me.username, avatarOf(me.avatarId), me.rank, me.level, me.streak, me.titleId, riftSealed = true),
            onDismiss = { sharing = false },
        )
    }

    var removing by remember { mutableStateOf<PartyMemberDto?>(null) }
    SystemWindow(label = stringResource(R.string.party_members_label, party.members.size, party.maxMembers)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val hits = party.rift.hits.associate { it.userId to it.damage }
            party.members.forEach { m ->
                MemberRow(m, avatarOf(m.avatarId), hits[m.userId] ?: 0, isMe = m.userId == ui.myUserId, optionsSlot = iLead, canRemove = iLead && m.userId != ui.myUserId) { removing = m }
            }
        }
    }

    SystemWindow(label = stringResource(R.string.party_chat_label)) {
        Text(stringResource(R.string.party_chat_hint), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
        GlowButton(stringResource(R.string.party_chat_open), onOpenChat, Modifier.fillMaxWidth())
    }

    SystemWindow(label = stringResource(R.string.party_invite_label)) {
        val code = party.inviteCode
        if (code != null) {
            Text(
                code.chunked(4).joinToString(" "),
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
                color = RzColors.Cyan,
            )
            party.inviteExpiresAt?.let { Text(stringResource(R.string.party_invite_until, shortDate(it)), color = RzColors.TextMuted, style = MaterialTheme.typography.bodySmall) }
            GlowButton(stringResource(R.string.party_share), onShare, Modifier.fillMaxWidth())
        } else {
            Text(stringResource(R.string.party_invite_expired), color = RzColors.TextMuted)
        }
        if (iLead) {
            LineButton(stringResource(R.string.party_new_code), onRenew, Modifier.fillMaxWidth(), enabled = !ui.busy)
        }
    }

    var leaving by remember { mutableStateOf(false) }
    LineButton(stringResource(R.string.party_leave), { leaving = true }, Modifier.fillMaxWidth(), enabled = !ui.busy)

    if (leaving) {
        Confirm(
            stringResource(if (iLead && party.members.size > 1) R.string.party_leave_confirm_leader else R.string.party_leave_confirm),
            stringResource(R.string.party_leave),
            onConfirm = { leaving = false; onLeave() },
            onDismiss = { leaving = false },
        )
    }
    removing?.let { m ->
        Confirm(
            stringResource(R.string.party_remove_confirm, m.username),
            stringResource(R.string.party_remove),
            onConfirm = { removing = null; onRemove(m.userId) },
            onDismiss = { removing = null },
        )
    }
}

/** The weekly shared boss: HP drains as the party finishes quests. */
@Composable
private fun RiftWindow(party: PartyDto, onShare: (() -> Unit)?) {
    val r = party.rift
    val cleared = r.clearedAt != null
    SystemWindow(label = stringResource(R.string.party_rift_label, term("rift")), emphasis = true) {
        val left = (r.hp - r.damage).coerceAtLeast(0)
        Text(
            if (cleared) stringResource(R.string.party_rift_sealed) else stringResource(R.string.party_rift_hp, left, r.hp),
            style = MaterialTheme.typography.titleLarge,
            color = if (cleared) RzColors.Cyan else RzColors.TextPrimary,
        )
        // HP drains in violet; once sealed the bar fills with the cyan-to-violet seal.
        if (cleared) EnergyBar(1f, Modifier.fillMaxWidth())
        else EnergyBar(if (r.hp == 0) 0f else left / r.hp.toFloat(), Modifier.fillMaxWidth(), color = RzColors.Azure)
        Text(
            stringResource(if (cleared) R.string.party_rift_cleared else R.string.party_rift_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (cleared) RzColors.Cyan else RzColors.TextMuted,
        )
        if (cleared && onShare != null) {
            LineButton(stringResource(R.string.share_rift), onShare, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberRow(m: PartyMemberDto, avatar: AvatarSpec, hits: Int, isMe: Boolean, optionsSlot: Boolean, canRemove: Boolean, onRemove: () -> Unit) {
    // A screen reader hears one stop per member; the options button stays its own stop.
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        AvatarSigil(avatar, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // The tags stay whole: with large text they move below the name instead of splitting.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(m.username, color = RzColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                // "Leader", "You" or both: who runs the party, and which row is yours.
                val tags = listOfNotNull(
                    stringResource(R.string.party_leader).takeIf { m.role == "leader" },
                    stringResource(R.string.party_you).takeIf { isMe },
                )
                if (tags.isNotEmpty()) {
                    Text(tags.joinToString("\u00A0·\u00A0"), color = RzColors.Azure, style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                stringResource(R.string.party_member_line, m.rank, m.level),
                color = RzColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            m.titleId?.let { id ->
                Spacer(Modifier.size(4.dp))
                app.rankzero.core.designsystem.component.OrnamentalTitleFrame(
                    name = titleName(id),
                    rarity = app.rankzero.core.designsystem.component.rarityForTitle(id),
                    frameId = app.rankzero.core.designsystem.component.frameIdForTitle(id),
                    unlocked = true,
                    size = app.rankzero.core.designsystem.component.TitleFrameSize.INLINE,
                )
                Spacer(Modifier.size(4.dp))
            }
            // Today, streak and damage each stay whole: on a narrow phone the next one moves down a line.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                val (text, color) = when (m.today) {
                    "done" -> stringResource(R.string.party_today_done) to RzColors.Success // "done" is green everywhere
                    "rest" -> stringResource(R.string.party_today_rest) to RzColors.TextMuted
                    else -> stringResource(R.string.party_today_open) to RzColors.TextFaint
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (m.today == "done") RzIconView(RzIcon.CHECK, RzColors.Success, size = 14.dp)
                    Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                if (m.streak > 0) {
                    val streak = stringResource(R.string.today_streak, m.streak)
                    Row(
                        Modifier.clearAndSetSemantics { this.text = AnnotatedString(streak) }, // the flame and "3" read as "3-day streak"
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        RzIconView(RzIcon.FLAME, RzColors.Warning, size = 13.dp)
                        Text("${m.streak}", color = RzColors.Warning, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                if (hits > 0) {
                    Text(stringResource(R.string.party_hits, hits), color = RzColors.SoftCyan, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        RankBadge(runCatching { Rank.valueOf(m.rank) }.getOrDefault(Rank.F), size = 36.dp, contentDescription = null) // the line above says the rank
        if (canRemove) {
            // Removing someone is rare: it sits behind an options button, not on every row.
            var menu by remember { mutableStateOf(false) }
            val options = stringResource(R.string.party_member_options, m.username)
            Box {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { menu = true }.semantics { contentDescription = options },
                    contentAlignment = Alignment.Center,
                ) { RzIconView(RzIcon.MORE, RzColors.TextMuted, size = 20.dp) }
                SystemMenu(expanded = menu, onDismiss = { menu = false }) {
                    SystemMenuItem(stringResource(R.string.party_remove_from), onClick = { menu = false; onRemove() }, danger = true)
                }
            }
        } else if (optionsSlot) {
            Spacer(Modifier.size(48.dp)) // keeps the rank badges in one column
        }
    }
}

@Composable
private fun Confirm(text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    SystemDialog(
        onDismiss = onDismiss,
        text = text,
        confirmLabel = action,
        onConfirm = onConfirm,
        destructive = true,
        dismissLabel = stringResource(R.string.action_cancel),
    )
}

/** "Dec 18" in the phone's own order and language. */
private fun shortDate(iso: String): String = runCatching {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
    DateTimeFormatter.ofPattern(pattern).format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
}.getOrDefault(iso.take(10))
