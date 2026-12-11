package app.rankzero.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.min

enum class Rank(val color: Color) {
    E(RzColors.RankE), D(RzColors.RankD), C(RzColors.RankC), B(RzColors.RankB), A(RzColors.RankA), S(RzColors.RankS),
}

/** Rank badge in the Hairline look: a thin ring in the rank's colour, a small dot at the top and a serif letter. */
@Composable
fun RankBadge(rank: Rank, modifier: Modifier = Modifier, size: Dp = 56.dp, contentDescription: String = "Rank ${rank.name}") {
    Box(
        modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = (this.size.minDimension / 46f).coerceAtLeast(1.dp.toPx())
            val dot = this.size.minDimension * 0.05f
            val r = min(this.size.width, this.size.height) / 2f - dot - stroke
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(rank.color, r, c, style = Stroke(width = stroke))
            drawCircle(rank.color, dot, Offset(c.x, c.y - r))
        }
        Text(
            rank.name,
            color = RzColors.TextPrimary,
            fontFamily = FontFamily.Serif,
            fontSize = (size.value * 0.4f).sp,
        )
    }
}
