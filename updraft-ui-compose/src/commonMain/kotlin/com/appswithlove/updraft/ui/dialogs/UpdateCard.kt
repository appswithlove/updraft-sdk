package com.appswithlove.updraft.ui.dialogs

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appswithlove.updraft.UpdateState
import com.appswithlove.updraft.UpdateState.FailureReason
import com.appswithlove.updraft.UpdraftEvent
import com.appswithlove.updraft.ui.feedback.CharcoalGrey
import com.appswithlove.updraft.ui.feedback.UpdraftYellow
import com.appswithlove.updraft.ui.resources.Res
import com.appswithlove.updraft.ui.resources.updraft_updateCard_build
import com.appswithlove.updraft.ui.resources.updraft_updateCard_cancelDownload
import com.appswithlove.updraft.ui.resources.updraft_updateCard_cancelInstall
import com.appswithlove.updraft.ui.resources.updraft_updateCard_downloadProgress
import com.appswithlove.updraft.ui.resources.updraft_updateCard_downloading
import com.appswithlove.updraft.ui.resources.updraft_updateCard_failedCanceled
import com.appswithlove.updraft.ui.resources.updraft_updateCard_failedDownload
import com.appswithlove.updraft.ui.resources.updraft_updateCard_failedInstall
import com.appswithlove.updraft.ui.resources.updraft_updateCard_hideNotes
import com.appswithlove.updraft.ui.resources.updraft_updateCard_installButton
import com.appswithlove.updraft.ui.resources.updraft_updateCard_installed
import com.appswithlove.updraft.ui.resources.updraft_updateCard_installing
import com.appswithlove.updraft.ui.resources.updraft_updateCard_installingHint
import com.appswithlove.updraft.ui.resources.updraft_updateCard_laterButton
import com.appswithlove.updraft.ui.resources.updraft_updateCard_openButton
import com.appswithlove.updraft.ui.resources.updraft_updateCard_showNotes
import com.appswithlove.updraft.ui.resources.updraft_updateCard_title
import com.appswithlove.updraft.ui.resources.updraft_updateCard_whatsNew
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import org.jetbrains.compose.resources.stringResource

private class CardColors(val surface: Color, val text: Color, val muted: Color, val soft: Color, val error: Color)

private val LightColors =
    CardColors(Color.White, Color(0xFF212124), Color(0xFF6A6A70), Color(0xFFF0F0F2), Color(0xFFB3261E))
private val DarkColors =
    CardColors(Color(0xFF2F2F33), Color.White, Color(0xFFB4B4BA), Color(0xFF3F3F45), Color(0xFFFFB4AB))

private val HeaderShape = RoundedCornerShape(12.dp)

@Composable
private fun cardColors() = if (isSystemInDarkTheme()) DarkColors else LightColors

/**
 * Offers an update without blocking the app: it floats above the content and stays there while the
 * update downloads. Brings its own colors, since the host app's theme is unknown.
 *
 * @param state null as long as the user hasn't started the update.
 * @param canInstall false when the update can only be opened in the browser or the Updraft app.
 */
@Composable
fun UpdateCard(
    event: UpdraftEvent.UpdateAvailable,
    state: UpdateState?,
    canInstall: Boolean,
    appIcon: ImageBitmap?,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onLater: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardSurface(modifier) {
        when (state) {
            is UpdateState.Downloading -> DownloadingContent(state, appIcon, onCancel)
            UpdateState.Installing -> InstallingContent(appIcon, onCancel)
            is UpdateState.Failed, null -> AvailableContent(
                event = event,
                failure = (state as? UpdateState.Failed)?.reason,
                canInstall = canInstall,
                appIcon = appIcon,
                onInstall = onInstall,
                onOpen = onOpen,
                onLater = onLater,
            )
        }
    }
}

/** Short confirmation in the freshly installed version. */
@Composable
fun UpdateInstalledCard(version: String, appIcon: ImageBitmap?, modifier: Modifier = Modifier) {
    CardSurface(modifier) {
        Header(
            appIcon = appIcon,
            title = stringResource(Res.string.updraft_updateCard_installed),
            subtitle = version,
        )
    }
}

@Composable
private fun CardSurface(modifier: Modifier, content: @Composable () -> Unit) {
    val colors = cardColors()
    // No top inset: it would add an invisible strip above the card.
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Box(
        modifier = modifier.fillMaxWidth().windowInsetsPadding(insets).padding(12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            contentColor = colors.text,
            shadowElevation = 10.dp,
        ) {
            // The default body style is spaced for long text and looks loose at this size.
            ProvideTextStyle(LocalTextStyle.current.copy(letterSpacing = 0.sp)) {
                Column(
                    modifier = Modifier.animateContentSize().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) { content() }
            }
        }
    }
}

@Composable
private fun versionLabel(event: UpdraftEvent.UpdateAvailable): String? {
    val name = event.versionName?.ifBlank { null }
    val build = event.version?.ifBlank { null }
    return when {
        build == null -> name
        name == null -> stringResource(Res.string.updraft_updateCard_build, build)
        else -> "$name ($build)"
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun AvailableContent(
    event: UpdraftEvent.UpdateAvailable,
    failure: FailureReason?,
    canInstall: Boolean,
    appIcon: ImageBitmap?,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onLater: () -> Unit,
) {
    val notes = remember(event.whatsNew) { parseReleaseNotes(event.whatsNew) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val age = event.createAt
        ?.let { parseCreateAt(it) }
        ?.let { relativeAgePhrase(relativeAge(it, Clock.System.now())) }

    val toggleLabel = stringResource(
        if (expanded) Res.string.updraft_updateCard_hideNotes else Res.string.updraft_updateCard_showNotes,
    )
    Header(
        appIcon = appIcon,
        title = stringResource(Res.string.updraft_updateCard_title),
        subtitle = listOfNotNull(versionLabel(event), age).joinToString(" · "),
        modifier = if (notes == null) {
            Modifier
        } else {
            Modifier.clip(HeaderShape)
                .clickable(onClickLabel = toggleLabel, role = Role.Button) { expanded = !expanded }
        },
    ) {
        if (notes != null) Chevron(up = !expanded)
    }

    if (expanded && notes != null) Notes(notes)
    if (failure != null) FailureMessage(failure)

    // When Android refuses the build, trying again fails again. The download page is the way out.
    val install = canInstall && failure != FailureReason.Install
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val colors = cardColors()
        CardButton(
            text = stringResource(Res.string.updraft_updateCard_laterButton),
            container = colors.soft,
            content = colors.text,
            weight = 1f,
            onClick = onLater,
        )
        CardButton(
            text = stringResource(
                if (install) Res.string.updraft_updateCard_installButton else Res.string.updraft_updateCard_openButton,
            ),
            container = UpdraftYellow,
            content = CharcoalGrey,
            weight = 1.3f,
            onClick = if (install) onInstall else onOpen,
        )
    }
}

@Composable
private fun DownloadingContent(state: UpdateState.Downloading, appIcon: ImageBitmap?, onCancel: () -> Unit) {
    val total = state.totalBytes?.takeIf { it > 0 }
    Header(
        appIcon = appIcon,
        title = stringResource(Res.string.updraft_updateCard_downloading),
        subtitle = total
            ?.let { stringResource(Res.string.updraft_updateCard_downloadProgress, state.downloadedBytes.toMb(), it.toMb()) }
            .orEmpty(),
    ) {
        CancelButton(stringResource(Res.string.updraft_updateCard_cancelDownload), onCancel)
    }
    ProgressBar(total?.let { state.downloadedBytes.toFloat() / it })
}

@Composable
private fun InstallingContent(appIcon: ImageBitmap?, onCancel: () -> Unit) {
    Header(
        appIcon = appIcon,
        title = stringResource(Res.string.updraft_updateCard_installing),
        subtitle = stringResource(Res.string.updraft_updateCard_installingHint),
    ) {
        CancelButton(stringResource(Res.string.updraft_updateCard_cancelInstall), onCancel)
    }
    ProgressBar(progress = null)
}

@Composable
private fun Header(
    appIcon: ImageBitmap?,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (appIcon != null) {
            // Same shape as the header's touch area, which would otherwise cut only the left corners.
            Image(appIcon, contentDescription = null, modifier = Modifier.size(40.dp).clip(HeaderShape))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            if (subtitle.isNotEmpty()) {
                Text(text = subtitle, color = cardColors().muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
        trailing()
    }
}

@Composable
private fun Notes(notes: ReleaseNotes) {
    Column(
        modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.updraft_updateCard_whatsNew),
            modifier = Modifier.padding(bottom = 4.dp),
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        notes.lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (notes.isList) {
                    Box(Modifier.padding(top = 6.5.dp).size(5.dp).background(UpdraftYellow, CircleShape))
                }
                Text(line, fontSize = 14.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun FailureMessage(reason: FailureReason) {
    val text = when (reason) {
        FailureReason.Canceled -> Res.string.updraft_updateCard_failedCanceled
        FailureReason.Download -> Res.string.updraft_updateCard_failedDownload
        FailureReason.Install -> Res.string.updraft_updateCard_failedInstall
    }
    Text(
        text = stringResource(text),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = cardColors().error,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

@Composable
private fun RowScope.CardButton(text: String, container: Color, content: Color, weight: Float, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.weight(weight).heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ProgressBar(progress: Float?) {
    val modifier = Modifier.fillMaxWidth()
    val track = cardColors().soft
    if (progress == null) {
        LinearProgressIndicator(modifier, color = UpdraftYellow, trackColor = track, strokeCap = StrokeCap.Round)
    } else {
        LinearProgressIndicator(
            progress = { progress },
            modifier = modifier,
            color = UpdraftYellow,
            trackColor = track,
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun CancelButton(label: String, onClick: () -> Unit) {
    val color = cardColors().muted
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(17.dp)
            .drawBehind {
                val stroke = 2.dp.toPx()
                drawLine(color, Offset.Zero, Offset(size.width, size.height), stroke, StrokeCap.Round)
                drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
            },
    )
}

@Composable
private fun Chevron(up: Boolean) {
    val color = cardColors().muted
    Box(
        modifier = Modifier
            .size(40.dp)
            .padding(horizontal = 14.dp, vertical = 17.dp)
            .drawBehind {
                val stroke = 2.dp.toPx()
                val edge = if (up) size.height else 0f
                val tip = Offset(size.width / 2, size.height - edge)
                drawLine(color, Offset(0f, edge), tip, stroke, StrokeCap.Round)
                drawLine(color, tip, Offset(size.width, edge), stroke, StrokeCap.Round)
            },
    )
}

private fun Long.toMb(): String = ((this + 500_000) / 1_000_000).toString()
