package app.rankzero.android.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.theme.RzColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The title every tab opens with (same size and colour on all of them), with an optional muted line below. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = RzColors.TextPrimary)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
    }
}

/**
 * Title row for screens opened from a tab (Exercise, Check-in, Party chat): a back arrow with a
 * 48dp touch target that TalkBack reads as "Back", the title, and optional [trailing] content.
 */
@Composable
fun BackHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.headlineSmall,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val back = stringResource(R.string.action_back)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = back },
            contentAlignment = Alignment.Center,
        ) { RzIconView(RzIcon.BACK, RzColors.TextPrimary) }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = titleStyle, color = RzColors.TextPrimary)
        trailing()
    }
}

/** A quest day ("2026-12-11") as people say it ("Fri, Dec 11"), in the phone's language and word order. */
fun friendlyDate(isoDate: String, locale: Locale = Locale.getDefault()): String = runCatching {
    LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale))
}.getOrDefault(isoDate)
