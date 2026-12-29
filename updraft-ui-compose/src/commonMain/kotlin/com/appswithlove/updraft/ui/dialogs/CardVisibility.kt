package com.appswithlove.updraft.ui.dialogs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

// Overshoots by about 5% of the card's height, which stays within the padding around the card.
private val EnterSpring = spring<Float>(dampingRatio = 0.7f, stiffness = 380f)
private val ExitSpring = spring<Float>(dampingRatio = 0.9f, stiffness = 700f)

// Updates are found right after the app starts. Without the wait, the card slides in behind the splash screen.
private const val ENTER_DELAY_MS = 500L

/**
 * Whether a card is shown. Lives outside the composition, so a card that moves to the next screen
 * is simply there and doesn't slide in again.
 */
class CardVisibility {
    internal val progress = Animatable(0f)

    var isShown by mutableStateOf(false)
        private set

    fun show() {
        isShown = true
    }

    fun hide() {
        isShown = false
    }
}

/**
 * Slides [content] in from the bottom edge and back out. [onEnter] runs when it starts to slide in, but not when it
 * only moves to the next screen. [onHidden] runs once it is gone.
 */
@Composable
fun AnimatedCard(
    visibility: CardVisibility,
    onEnter: () -> Unit,
    onHidden: () -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = visibility.progress
    LaunchedEffect(visibility.isShown) {
        if (visibility.isShown) {
            delay(ENTER_DELAY_MS)
            if (progress.value == 0f) onEnter()
            progress.animateTo(1f, EnterSpring)
        } else {
            progress.animateTo(0f, ExitSpring)
            onHidden()
        }
    }
    Box(
        Modifier.graphicsLayer {
            translationY = (1f - progress.value) * size.height
            alpha = progress.value.coerceIn(0f, 1f)
        },
    ) { content() }
}
