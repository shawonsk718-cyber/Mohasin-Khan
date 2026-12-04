package com.example.ui.components

import android.webkit.WebView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.audio.AudioPlaybackState
import com.example.model.FloatingSizePreset
import kotlin.math.roundToInt

@Composable
fun FloatingWebWindowOverlay(
    portalUrl: String,
    portalTitle: String,
    preset: FloatingSizePreset,
    isMinimized: Boolean,
    audioState: AudioPlaybackState,
    reloadSignal: Long,
    onPresetSelected: (FloatingSizePreset) -> Unit,
    onMinimizeToggle: (Boolean) -> Unit,
    onToggleAudio: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val parentMaxWidth = maxWidth
        val parentMaxHeight = maxHeight
        val containerWidthPx = with(density) { parentMaxWidth.toPx() }
        val containerHeightPx = with(density) { parentMaxHeight.toPx() }

        var customWidthDp by remember { mutableStateOf<Float?>(null) }
        var customHeightDp by remember { mutableStateOf<Float?>(null) }

        val targetWidthDp = customWidthDp?.dp ?: (parentMaxWidth * preset.widthFraction).coerceIn(220.dp, parentMaxWidth - 16.dp)
        val targetHeightDp = customHeightDp?.dp ?: (parentMaxHeight * preset.heightFraction).coerceIn(210.dp, parentMaxHeight - 24.dp)

        val animatedWidth by animateDpAsState(
            targetValue = if (isMinimized) 172.dp else targetWidthDp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f),
            label = "floatingWidth"
        )
        val animatedHeight by animateDpAsState(
            targetValue = if (isMinimized) 54.dp else targetHeightDp,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f),
            label = "floatingHeight"
        )

        val currentWidthPx = with(density) { animatedWidth.toPx() }
        val currentHeightPx = with(density) { animatedHeight.toPx() }

        var offsetX by remember { mutableFloatStateOf(((containerWidthPx - currentWidthPx) / 2f).coerceAtLeast(16f)) }
        var offsetY by remember { mutableFloatStateOf(((containerHeightPx - currentHeightPx) / 2.4f).coerceAtLeast(48f)) }

        LaunchedEffect(containerWidthPx, containerHeightPx, currentWidthPx, currentHeightPx) {
            val maxX = (containerWidthPx - currentWidthPx - 12f).coerceAtLeast(12f)
            val maxY = (containerHeightPx - currentHeightPx - 16f).coerceAtLeast(16f)
            offsetX = offsetX.coerceIn(12f, maxX)
            offsetY = offsetY.coerceIn(16f, maxY)
        }

        var floatingWebView by remember { mutableStateOf<WebView?>(null) }
        var canGoBack by remember { mutableStateOf(false) }
        var localReload by remember { mutableIntStateOf(0) }

        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .width(animatedWidth)
                .height(animatedHeight)
                .shadow(
                    elevation = 20.dp,
                    shape = RoundedCornerShape(if (isMinimized) 28.dp else 22.dp),
                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                ),
            shape = RoundedCornerShape(if (isMinimized) 28.dp else 22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                    )
                )
            )
        ) {
            AnimatedContent(
                targetState = isMinimized,
                transitionSpec = {
                    (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith
                        (fadeOut() + scaleOut(targetScale = 0.92f))
                },
                label = "floatingMinimizeTransition"
            ) { minimized ->
                if (minimized) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val maxX = (containerWidthPx - currentWidthPx - 12f).coerceAtLeast(12f)
                                    val maxY = (containerHeightPx - currentHeightPx - 16f).coerceAtLeast(16f)
                                    offsetX = (offsetX + dragAmount.x).coerceIn(12f, maxX)
                                    offsetY = (offsetY + dragAmount.y).coerceIn(16f, maxY)
                                }
                            }
                            .clickable { onMinimizeToggle(false) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary)
                        )
                        Text(
                            text = portalTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = { onMinimizeToggle(false) },
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("floating_restore_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Expand floating window",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("floating_bubble_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Turn off floating window",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val maxX = (containerWidthPx - currentWidthPx - 12f).coerceAtLeast(12f)
                                            val maxY = (containerHeightPx - currentHeightPx - 16f).coerceAtLeast(16f)
                                            offsetX = (offsetX + dragAmount.x).coerceIn(12f, maxX)
                                            offsetY = (offsetY + dragAmount.y).coerceIn(16f, maxY)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag floating window",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = portalTitle,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                FloatingSizePreset.entries.forEach { sizeOption ->
                                    val selected = customWidthDp == null && preset == sizeOption
                                    Surface(
                                        onClick = {
                                            customWidthDp = null
                                            customHeightDp = null
                                            onPresetSelected(sizeOption)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        modifier = Modifier
                                            .padding(horizontal = 2.dp)
                                            .testTag("floating_size_${sizeOption.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = sizeOption.label.take(1),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                if (audioState.currentTrack != null) {
                                    IconButton(
                                        onClick = onToggleAudio,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (audioState.isPlaying) {
                                                Icons.Rounded.Pause
                                            } else {
                                                Icons.Rounded.PlayArrow
                                            },
                                            contentDescription = "Toggle music",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .size(14.dp)
                                    )
                                }

                                if (canGoBack) {
                                    IconButton(
                                        onClick = { floatingWebView?.goBack() },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Back",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        localReload++
                                        floatingWebView?.reload()
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Reload portal",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onMinimizeToggle(true) },
                                    modifier = Modifier
                                        .size(30.dp)
                                        .testTag("floating_minimize_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Remove,
                                        contentDescription = "Minimize floating window",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }

                                IconButton(
                                    onClick = onClose,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .testTag("floating_close_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Turn off floating window",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            EmbeddedWebView(
                                targetUrl = portalUrl,
                                reloadSignal = reloadSignal + localReload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                onWebViewReady = { floatingWebView = it },
                                onCanGoBackChanged = { canGoBack = it }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(28.dp)
                                .pointerInput(parentMaxWidth, parentMaxHeight) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val dxDp = with(density) { dragAmount.x.toDp().value }
                                        val dyDp = with(density) { dragAmount.y.toDp().value }
                                        val baseW = customWidthDp ?: targetWidthDp.value
                                        val baseH = customHeightDp ?: targetHeightDp.value
                                        customWidthDp = (baseW + dxDp).coerceIn(210f, parentMaxWidth.value - 16f)
                                        customHeightDp = (baseH + dyDp).coerceIn(200f, parentMaxHeight.value - 24f)
                                    }
                                },
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                            )
                        }
                    }
                }
            }
        }
    }
}
