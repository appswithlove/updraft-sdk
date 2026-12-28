package com.appswithlove.updraft.ui.dialogs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.appswithlove.updraft.ui.feedback.CharcoalGrey
import com.appswithlove.updraft.ui.feedback.UpdraftYellow
import com.appswithlove.updraft.ui.resources.Res
import com.appswithlove.updraft.ui.resources.updraft_feedbackCard_close
import com.appswithlove.updraft.ui.resources.updraft_feedbackCard_disabledDescription
import com.appswithlove.updraft.ui.resources.updraft_feedbackCard_disabledTitle
import com.appswithlove.updraft.ui.resources.updraft_feedbackCard_hintDescription
import com.appswithlove.updraft.ui.resources.updraft_feedbackCard_hintTitle
import org.jetbrains.compose.resources.stringResource

/** Tells the user that shaking opens the feedback screen, without blocking the app. */
@Composable
fun FeedbackHintCard(onClose: () -> Unit, modifier: Modifier = Modifier) {
    CardSurface(modifier) {
        Header(
            icon = { ShakingPhone(shakes = true) },
            title = stringResource(Res.string.updraft_feedbackCard_hintTitle),
            subtitle = stringResource(Res.string.updraft_feedbackCard_hintDescription),
        ) {
            CloseButton(stringResource(Res.string.updraft_feedbackCard_close), onClose)
        }
    }
}

/** Tells the user that shaking no longer opens the feedback screen. */
@Composable
fun FeedbackDisabledCard(onClose: () -> Unit, modifier: Modifier = Modifier) {
    CardSurface(modifier) {
        Header(
            icon = { ShakingPhone(shakes = false) },
            title = stringResource(Res.string.updraft_feedbackCard_disabledTitle),
            subtitle = stringResource(Res.string.updraft_feedbackCard_disabledDescription),
        ) {
            CloseButton(stringResource(Res.string.updraft_feedbackCard_close), onClose)
        }
    }
}

@Composable
private fun ShakingPhone(shakes: Boolean) {
    val angle = remember { Animatable(0f) }
    if (shakes) {
        LaunchedEffect(Unit) {
            repeat(4) {
                angle.animateTo(16f, tween(90))
                angle.animateTo(-16f, tween(180))
                angle.animateTo(0f, tween(90))
            }
        }
    }
    Box(Modifier.size(40.dp).background(UpdraftYellow, HeaderShape).padding(8.dp)) {
        Canvas(Modifier.size(24.dp)) {
            val line = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
            val phone = Size(11.dp.toPx(), 19.dp.toPx())
            rotate(angle.value) {
                drawRoundRect(
                    color = CharcoalGrey,
                    topLeft = Offset(center.x - phone.width / 2, center.y - phone.height / 2),
                    size = phone,
                    cornerRadius = CornerRadius(3.dp.toPx()),
                    style = line,
                )
                val home = 1.5.dp.toPx()
                val homeY = center.y + phone.height / 2 - 4.dp.toPx()
                drawLine(CharcoalGrey, Offset(center.x - home, homeY), Offset(center.x + home, homeY), line.width, StrokeCap.Round)
            }
            if (shakes) {
                val reach = 4.dp.toPx()
                for (x in listOf(1.dp.toPx(), size.width - 1.dp.toPx())) {
                    drawLine(CharcoalGrey, Offset(x, center.y - reach), Offset(x, center.y + reach), line.width, StrokeCap.Round)
                }
            } else {
                drawLine(CharcoalGrey, Offset(2.dp.toPx(), 2.dp.toPx()), Offset(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), line.width, StrokeCap.Round)
            }
        }
    }
}
