package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

val LocalIsDarkTheme = compositionLocalOf { false }

data class GlassNavItem(
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val selected: Boolean,
  val testTag: String,
  val onClick: () -> Unit,
)

/**
 * Applies the real Kyant0/Backdrop liquid-glass look (verified against the published
 * `io.github.kyant0:backdrop-android:2.0.1` sources — the HighlightStyle/Shadow/lens()
 * signatures below are read straight from that jar, not guessed from documentation that
 * could not be fetched):
 *  - [com.kyant.backdrop.effects.vibrancy], [com.kyant.backdrop.effects.blur],
 *    [com.kyant.backdrop.effects.lens] for the base frosted/refractive surface.
 *  - `chromaticAberration = true` by default: the lens effect's real RGB-channel dispersion
 *    at the refracted edge — the colour-fringing look that is the signature of Apple's
 *    actual Liquid Glass material.
 *  - `depthEffect = true` by default: the lens effect's other real parameter, skewing the
 *    refraction to read as a thicker/more three-dimensional piece of glass. This is a more
 *    opinionated, stronger look than the library's own default (`false`) — if any surface
 *    reads as too heavy, pass `depthEffect = false` for that call site.
 *  - `highlight = { Highlight.Ambient }`: previously `Highlight.Default`, which draws a
 *    directional 45°-angled bright stroke (`HighlightStyle.Default`) — that single-direction
 *    specular line is what read as an unwanted "white border" on this dark theme.
 *    `Highlight.Ambient` keeps a highlight (so edges aren't totally flat) but uses
 *    `HighlightStyle.Ambient`, which blends from all sides rather than one bright edge —
 *    confirmed from the HighlightStyle source to use `DrawScope.DefaultBlendMode` (SrcOver)
 *    and a lower default intensity (0.38 vs Default's 0.5 alpha, both resolved against this
 *    theme's dark tint below), instead of `Default`'s `BlendMode.Plus` which is what made the
 *    stroke read as bright white regardless of the surface tint under it. If still too
 *    visible, pass `highlight = null` for that call site to go back to no rim light at all.
 *  - `innerShadow = { InnerShadow.Default }`: a soft inward shadow along the same edge,
 *    confirmed from the InnerShadow/InnerShadowModifier source as a real, independent
 *    `drawBackdrop` parameter this project was not passing — it reads as a slight concave
 *    "pressed into glass" depth cue rather than a flat tinted rectangle.
 */
@Composable
fun Modifier.liquidGlass(
  backdrop: Backdrop?,
  isDarkTheme: Boolean = LocalIsDarkTheme.current,
  shape: Shape = RoundedCornerShape(22.dp),
  blurRadius: Dp = 18.dp,
  refractionHeight: Dp = 10.dp,
  refractionAmount: Dp = 20.dp,
  chromaticAberration: Boolean = true,
  depthEffect: Boolean = true,
  surfaceAlpha: Float = if (isDarkTheme) 0.72f else 0.78f,
): Modifier {
  if (backdrop == null) return this
  val tintColor =
    if (isDarkTheme) {
      Color(0xFF242320).copy(alpha = surfaceAlpha)
    } else {
      Color(0xFFFAF9F5).copy(alpha = surfaceAlpha)
    }
  return this.drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
      vibrancy()
      blur(blurRadius.toPx())
      lens(
        refractionHeight.toPx(),
        refractionAmount.toPx(),
        depthEffect = depthEffect,
        chromaticAberration = chromaticAberration,
      )
    },
    highlight = { Highlight.Ambient },
    shadow = { Shadow.Default },
    innerShadow = { InnerShadow.Default },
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
  val colors = MaterialTheme.colorScheme
  val capsuleTint =
    if (isDarkTheme) Color(0xFF242320).copy(alpha = 0.74f)
    else Color(0xFFFAF9F5).copy(alpha = 0.80f)
  val activePillTint =
    if (isDarkTheme) colors.primary.copy(alpha = 0.22f)
    else colors.primary.copy(alpha = 0.14f)

  Box(
    modifier = modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      modifier =
        Modifier.height(58.dp)
          .drawBackdrop(
            backdrop = backdrop,
            shape = { CircleShape },
            effects = {
              vibrancy()
              blur(22f.dp.toPx())
              lens(14f.dp.toPx(), 28f.dp.toPx(), depthEffect = true, chromaticAberration = true)
            },
            highlight = { Highlight.Ambient },
            shadow = { Shadow.Default },
            innerShadow = { InnerShadow.Default },
            onDrawSurface = { drawRect(capsuleTint) },
          )
          .padding(horizontal = 7.dp, vertical = 5.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      items.forEach { item ->
        Box(
          modifier =
            Modifier.fillMaxHeight()
              .clip(CircleShape)
              .then(
                if (item.selected) {
                  Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    effects = {
                      vibrancy()
                      blur(8f.dp.toPx())
                    },
                    highlight = { Highlight.Ambient },
                    onDrawSurface = { drawRect(activePillTint) },
                  )
                } else {
                  Modifier
                }
              )
              .clickable(onClick = item.onClick)
              .minimumInteractiveComponentSize()
              .padding(horizontal = 18.dp)
              .testTag(item.testTag),
          contentAlignment = Alignment.Center,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = if (item.selected) item.selectedIcon else item.unselectedIcon,
              contentDescription = item.label,
              tint = if (item.selected) colors.primary else colors.onSurfaceVariant,
              modifier = Modifier.size(19.dp),
            )
            Text(
              text = item.label,
              style = MaterialTheme.typography.labelMedium,
              color = if (item.selected) colors.primary else colors.onSurface,
            )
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
    if (isDarkTheme) Color(0xFF242320).copy(alpha = 0.74f)
    else Color(0xFFFAF9F5).copy(alpha = 0.80f)
  val activeTint =
    if (isDarkTheme) colors.primary.copy(alpha = 0.22f)
    else colors.primary.copy(alpha = 0.14f)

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
            blur(22f.dp.toPx())
            lens(14f.dp.toPx(), 28f.dp.toPx(), depthEffect = true, chromaticAberration = true)
          },
          highlight = { Highlight.Ambient },
          shadow = { Shadow.Default },
          innerShadow = { InnerShadow.Default },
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
                  effects = { vibrancy() },
                  highlight = { Highlight.Ambient },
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
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary

  Canvas(modifier = modifier.fillMaxSize()) {
    drawRect(color = bg)

    val warmWashAlpha = if (isDarkTheme) 0.08f else 0.06f
    val coolWashAlpha = if (isDarkTheme) 0.06f else 0.05f

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(primary.copy(alpha = warmWashAlpha), Color.Transparent),
          center = Offset(size.width * 0.18f, size.height * 0.16f),
          radius = size.maxDimension * 0.52f,
        ),
      center = Offset(size.width * 0.18f, size.height * 0.16f),
      radius = size.maxDimension * 0.52f,
    )

    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(secondary.copy(alpha = coolWashAlpha), Color.Transparent),
          center = Offset(size.width * 0.85f, size.height * 0.80f),
          radius = size.maxDimension * 0.55f,
        ),
      center = Offset(size.width * 0.85f, size.height * 0.80f),
      radius = size.maxDimension * 0.55f,
    )
  }
}
