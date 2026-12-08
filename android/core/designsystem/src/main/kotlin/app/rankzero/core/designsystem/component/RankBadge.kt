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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.ReadoutFamily
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class Rank(val color: Color) {
    E(RzColors.RankE), D(RzColors.RankD), C(RzColors.RankC), B(RzColors.RankB), A(RzColors.RankA), S(RzColors.RankS),
}

/** Hexagonal rank crest with the rank letter. */
@Composable
fun RankBadge(rank: Rank, modifier: Modifier = Modifier, size: Dp = 56.dp, contentDescription: String = "Rank ${rank.name}") {
    Box(
        modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val r = min(this.size.width, this.size.height) / 2f * 0.92f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val hex = Path().apply {
                for (i in 0 until 6) {
                    val a = Math.toRadians(60.0 * i - 90.0)
                    val p = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
                    if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                }
                close()
            }
            drawPath(hex, rank.color.copy(alpha = 0.14f))
            drawPath(hex, rank.color.copy(alpha = 0.25f), style = Stroke(width = 6.dp.toPx()))
            drawPath(hex, rank.color, style = Stroke(width = 1.5.dp.toPx()))
        }
        Text(
            rank.name,
            color = rank.color,
            fontFamily = ReadoutFamily,
            fontWeight = FontWeight.Black,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}
