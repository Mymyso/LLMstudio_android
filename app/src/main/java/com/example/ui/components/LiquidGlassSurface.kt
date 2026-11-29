package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

val LocalIsDarkTheme = compositionLocalOf { false }

data class GlassNavItem(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val selected: Boolean,
  val testTag: String,
  val onClick: () -> Unit,
)

@Composable
fun Modifier.liquidGlass(
  backdrop: Backdrop?,
  isDarkTheme: Boolean = LocalIsDarkTheme.current,
  shape: Shape = RoundedCornerShape(24.dp),
  blurRadius: Dp = 6.dp,
  refractionHeight: Dp = 18.dp,
  refractionAmount: Dp = 36.dp,
  surfaceAlpha: Float = if (isDarkTheme) 0.42f else 0.24f,
): Modifier {
  if (backdrop == null) return this
  val tintColor =
    if (isDarkTheme) {
      Color(0xFF1F1E1C).copy(alpha = surfaceAlpha)
    } else {
      Color.White.copy(alpha = surfaceAlpha)
    }
  return this.drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      vibrancy()
      blur(blurRadius.toPx())
      lens(refractionHeight.toPx(), refractionAmount.toPx(), depthEffect = true)
    },
    highlight = { Highlight.Default },
    shadow = { Shadow.Default },
    onDrawSurface = { drawRect(tintColor) },
  )
}

@Composable
fun LiquidGlassBottomBar(
  backdrop: Backdrop,
  items: List<GlassNavItem>,
  isDarkTheme: Boolean = LocalIsDarkTheme.current,
  modifier: Modifier = Modifier,
) {
  if (items.isEmpty()) return
  val colors = MaterialTheme.colorScheme
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  val selectedIndex = items.indexOfFirst { it.selected }.coerceAtLeast(0)
  val indicatorPos = remember { Animatable(selectedIndex.toFloat()) }
  val pressScale = remember { Animatable(1f) }
  var isDragging by remember { mutableStateOf(false) }

  LaunchedEffect(selectedIndex, isDragging) {
    if (!isDragging) {
      indicatorPos.animateTo(
        targetValue = selectedIndex.toFloat(),
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
          ),
      )
    }
  }

  val capsuleTint =
    if (isDarkTheme) Color(0xFF1E1D1B).copy(alpha = 0.44f)
    else Color.White.copy(alpha = 0.26f)
  val dropletBaseTint =
    if (isDarkTheme) Color(0xFF3A3732).copy(alpha = 0.46f)
    else Color.White.copy(alpha = 0.34f)
  val dropletAccentTint = colors.primary.copy(alpha = if (isDarkTheme) 0.22f else 0.14f)

  Box(
    modifier = modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    BoxWithConstraints(
      modifier =
        Modifier.width(236.dp)
          .height(48.dp)
          .drawBackdrop(
            backdrop = backdrop,
            shape = { CircleShape },
            effects = {
              vibrancy()
              blur(6f.dp.toPx())
              lens(14f.dp.toPx(), 28f.dp.toPx(), depthEffect = true)
            },
            highlight = { Highlight.Default },
            shadow = { Shadow.Default },
            onDrawSurface = { drawRect(capsuleTint) },
          )
          .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
      val slotWidthDp = maxWidth / items.size
      val slotWidthPx = with(density) { slotWidthDp.toPx() }.coerceAtLeast(1f)
      val maxIndex = (items.size - 1).toFloat()

      Box(
        modifier =
          Modifier.fillMaxSize().pointerInput(items.size, slotWidthPx) {
            detectHorizontalDragGestures(
              onDragStart = {
                isDragging = true
                scope.launch {
                  pressScale.animateTo(
                    1.10f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                  )
                }
              },
              onHorizontalDrag = { change, dragAmount ->
                change.consume()
                scope.launch {
                  val next = (indicatorPos.value + dragAmount / slotWidthPx).coerceIn(0f, maxIndex)
                  indicatorPos.snapTo(next)
                }
              },
              onDragEnd = {
                val targetIndex = indicatorPos.value.roundToInt().coerceIn(0, items.lastIndex)
                isDragging = false
                items[targetIndex].onClick()
                scope.launch {
                  indicatorPos.animateTo(
                    targetValue = targetIndex.toFloat(),
                    animationSpec =
                      spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                      ),
                  )
                }
                scope.launch {
                  pressScale.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                  )
                }
              },
              onDragCancel = {
                val targetIndex = indicatorPos.value.roundToInt().coerceIn(0, items.lastIndex)
                isDragging = false
                scope.launch {
                  indicatorPos.animateTo(
                    targetValue = targetIndex.toFloat(),
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy),
                  )
                }
                scope.launch { pressScale.animateTo(1f) }
              },
            )
          }
      ) {
        // Draggable Liquid Glass Droplet Pill Indicator
        Box(
          modifier =
            Modifier.offset { IntOffset((indicatorPos.value * slotWidthPx).roundToInt(), 0) }
              .width(slotWidthDp)
              .fillMaxHeight()
              .graphicsLayer {
                scaleX = pressScale.value
                scaleY = pressScale.value
              }
              .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                  vibrancy()
                  blur(3f.dp.toPx())
                  lens(22f.dp.toPx(), 44f.dp.toPx(), depthEffect = true, chromaticAberration = true)
                },
                highlight = { Highlight.Default },
                shadow = { Shadow.Default },
                onDrawSurface = {
                  drawRect(dropletBaseTint)
                  drawRect(dropletAccentTint)
                },
              )
        )

        // Tab Labels & Icons Overlay
        Row(
          modifier = Modifier.fillMaxSize(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val activeVisualIndex = indicatorPos.value.roundToInt().coerceIn(0, items.lastIndex)
          items.forEachIndexed { idx, item ->
            val visuallySelected = if (isDragging) idx == activeVisualIndex else item.selected
            Box(
              modifier =
                Modifier.weight(1f)
                  .fillMaxHeight()
                  .clip(CircleShape)
                  .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                  ) {
                    scope.launch {
                      pressScale.animateTo(1.08f, spring(stiffness = Spring.StiffnessMedium))
                      pressScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                    }
                    item.onClick()
                  }
                  .minimumInteractiveComponentSize()
                  .testTag(item.testTag),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  imageVector = if (visuallySelected) item.selectedIcon else item.unselectedIcon,
                  contentDescription = item.label,
                  tint = if (visuallySelected) colors.primary else colors.onSurface,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = item.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (visuallySelected) colors.primary else colors.onSurface,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun LiquidGlassNavRail(
  backdrop: Backdrop,
  items: List<GlassNavItem>,
  isDarkTheme: Boolean = LocalIsDarkTheme.current,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val railTint =
    if (isDarkTheme) Color(0xFF1E1D1B).copy(alpha = 0.46f)
    else Color.White.copy(alpha = 0.52f)
  val activeTint = colors.primary.copy(alpha = if (isDarkTheme) 0.24f else 0.16f)

  Column(
    modifier =
      modifier
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
        .width(84.dp)
        .drawBackdrop(
          backdrop = backdrop,
          shape = { RoundedCornerShape(28.dp) },
          effects = {
            vibrancy()
            blur(6f.dp.toPx())
            lens(18f.dp.toPx(), 36f.dp.toPx(), depthEffect = true)
          },
          highlight = { Highlight.Default },
          shadow = { Shadow.Default },
          onDrawSurface = { drawRect(railTint) },
        )
        .padding(vertical = 14.dp, horizontal = 8.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    items.forEach { item ->
      Column(
        modifier =
          Modifier.clip(RoundedCornerShape(18.dp))
            .then(
              if (item.selected) {
                Modifier.drawBackdrop(
                  backdrop = backdrop,
                  shape = { RoundedCornerShape(18.dp) },
                  effects = {
                    vibrancy()
                    blur(3f.dp.toPx())
                    lens(16f.dp.toPx(), 32f.dp.toPx(), depthEffect = true)
                  },
                  highlight = { Highlight.Default },
                  onDrawSurface = { drawRect(activeTint) },
                )
              } else {
                Modifier
              }
            )
            .clickable(onClick = item.onClick)
            .minimumInteractiveComponentSize()
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(item.testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(
          imageVector = if (item.selected) item.selectedIcon else item.unselectedIcon,
          contentDescription = item.label,
          tint = if (item.selected) colors.primary else colors.onSurfaceVariant,
          modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = item.label,
          style = MaterialTheme.typography.labelSmall,
          color = if (item.selected) colors.primary else colors.onSurface,
        )
      }
    }
  }
}

@Composable
fun LiquidAmbientCanvas(
  isDarkTheme: Boolean = isSystemInDarkTheme(),
  modifier: Modifier = Modifier,
) {
  val bg = MaterialTheme.colorScheme.background
  val cyanOrb = Color(0xFF00E5FF)
  val violetOrb = Color(0xFF7C3AED)
  val coralOrb = Color(0xFFFF4D6D)
  val emeraldOrb = Color(0xFF10B981)

  Canvas(modifier = modifier.fillMaxSize()) {
    drawRect(color = bg)

    val topLeftAlpha = if (isDarkTheme) 0.38f else 0.36f
    val topRightAlpha = if (isDarkTheme) 0.30f else 0.30f
    val bottomRightAlpha = if (isDarkTheme) 0.36f else 0.34f
    val bottomLeftAlpha = if (isDarkTheme) 0.28f else 0.28f

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(cyanOrb.copy(alpha = topLeftAlpha), Color.Transparent),
          center = Offset(size.width * 0.14f, size.height * 0.12f),
          radius = size.maxDimension * 0.46f,
        ),
      center = Offset(size.width * 0.14f, size.height * 0.12f),
      radius = size.maxDimension * 0.46f,
    )

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(coralOrb.copy(alpha = topRightAlpha), Color.Transparent),
          center = Offset(size.width * 0.86f, size.height * 0.16f),
          radius = size.maxDimension * 0.40f,
        ),
      center = Offset(size.width * 0.86f, size.height * 0.16f),
      radius = size.maxDimension * 0.40f,
    )

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(violetOrb.copy(alpha = bottomRightAlpha), Color.Transparent),
          center = Offset(size.width * 0.84f, size.height * 0.86f),
          radius = size.maxDimension * 0.50f,
        ),
      center = Offset(size.width * 0.84f, size.height * 0.86f),
      radius = size.maxDimension * 0.50f,
    )

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(emeraldOrb.copy(alpha = bottomLeftAlpha), Color.Transparent),
          center = Offset(size.width * 0.16f, size.height * 0.88f),
          radius = size.maxDimension * 0.42f,
        ),
      center = Offset(size.width * 0.16f, size.height * 0.88f),
      radius = size.maxDimension * 0.42f,
    )
  }
}
