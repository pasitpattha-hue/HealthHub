package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EnergyStatus
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalDivider
import com.example.ui.theme.CrystalGlassDock
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalGlassSurface
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceDark
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.CrystalRimBottom
import com.example.ui.theme.CrystalRimTop
import com.example.ui.theme.CrystalSheenIce
import com.example.ui.theme.CrystalSheenLight
import com.example.ui.theme.CrystalTeal
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SmokedCrystal
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.SpecularHighlight
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarmChampagne

/**
 * Primary Dark Obsidian Crystal Glass container.
 * Features refractive diagonal optical sheen, crisp 1dp prismatic specular rim,
 * and subtle obsidian depth shadow without heavy claymorphism artifacts.
 */
@Composable
fun CrystalCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    backgroundColor: Color = SmokedCrystal,
    borderColor: Color = SpecularBorder,
    topSpecularColor: Color = SpecularHighlight,
    accentGlow: Color? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val isDefaultSurface = backgroundColor == SmokedCrystal || backgroundColor == CrystalGlassSurface

    val baseBrush = if (isDefaultSurface) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xD9141F35),
                Color(0xCC0C1323),
                Color(0xD90A101D)
            ),
            start = Offset(0f, 0f),
            end = Offset(900f, 900f)
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = (backgroundColor.alpha * 1.05f).coerceAtMost(0.94f)),
                backgroundColor.copy(alpha = (backgroundColor.alpha * 0.85f).coerceAtLeast(0.55f))
            )
        )
    }

    val rimBrush = Brush.linearGradient(
        colors = listOf(
            accentGlow?.copy(alpha = 0.55f) ?: topSpecularColor.copy(alpha = 0.36f),
            borderColor.copy(alpha = 0.22f),
            CrystalRimBottom
        ),
        start = Offset(0f, 0f),
        end = Offset(800f, 800f)
    )

    val cardModifier = modifier
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
        .shadow(
            elevation = 10.dp,
            shape = shape,
            ambientColor = Color(0xFF010308),
            spotColor = (accentGlow ?: CrystalIce).copy(alpha = 0.16f)
        )
        .clip(shape)
        .background(baseBrush)
        .drawWithContent {
            // Subtle refractive diagonal sheen across the crystal pane
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        CrystalSheenLight,
                        Color.Transparent,
                        (accentGlow ?: CrystalIce).copy(alpha = 0.045f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                )
            )
            drawContent()
            // Top-edge micro specular catchlight line
            val r = cornerRadius.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        (accentGlow ?: Color.White).copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = (size.height * 0.28f).coerceAtLeast(1f)
                ),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        .border(width = 1.dp, brush = rimBrush, shape = shape)
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = accentGlow ?: CrystalIce),
                    onClick = onClick
                )
            } else Modifier
        )

    Box(modifier = cardModifier) {
        content()
    }
}

/**
 * Recessed Optical Glass Well for nested KPI tiles, chart canvases, and data rows inside a CrystalCard.
 */
@Composable
fun CrystalSurfaceWell(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    accentColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimColor = accentColor?.copy(alpha = 0.30f) ?: CrystalDivider
    val bgBrush = if (accentColor != null) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.12f),
                CrystalGlassWell
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                CrystalGlassWell,
                Color(0xE6060A14)
            )
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, rimColor, shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = accentColor ?: CrystalIce),
                        onClick = onClick
                    )
                } else Modifier
            )
    ) {
        content()
    }
}

/**
 * Clean typographic section header with subtle luminous crystal accent dot or icon.
 */
@Composable
fun CrystalSectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accentColor: Color = CrystalIce,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.14f))
                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.verticalGradient(listOf(accentColor, accentColor.copy(alpha = 0.25f)))
                        )
                )
            }
            Column {
                Text(
                    text = title,
                    color = TextPrimary,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = TextSecondary,
                        fontFamily = OutfitBodyFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * Optical Crystal Glass icon button with accessible 48dp minimum touch footprint.
 */
@Composable
fun CrystalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CrystalIce,
    accentBorder: Color = SpecularBorder,
    sizeDp: Dp = 42.dp,
    testTag: String? = null
) {
    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp, color = tint),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(sizeDp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(CrystalGlassElevated, CrystalGlassWell)
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(listOf(accentBorder.copy(alpha = 0.45f), CrystalRimBottom)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

/**
 * Luminous Crystal linear progress bar with smooth animation.
 */
@Composable
fun CrystalProgressBar(
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = Color(0xFF0A1222)
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(500),
        label = "crystal_progress"
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(trackColor)
            .border(0.75.dp, CrystalDivider, shape)
    ) {
        if (animatedProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.72f),
                                accentColor,
                                Color.White.copy(alpha = 0.75f)
                            )
                        )
                    )
            )
        }
    }
}

@Composable
fun CrystalBadge(
    status: EnergyStatus,
    modifier: Modifier = Modifier
) {
    val (accentCol, dotCol) = when (status) {
        EnergyStatus.DEFICIT -> Pair(EmeraldMist, EmeraldMist)
        EnergyStatus.MAINTENANCE -> Pair(WarmChampagne, WarmChampagne)
        EnergyStatus.SURPLUS -> Pair(SoftCoralRose, SoftCoralRose)
    }
    val shape = RoundedCornerShape(50)

    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(accentCol.copy(alpha = 0.22f), accentCol.copy(alpha = 0.09f))
                )
            )
            .border(1.dp, accentCol.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotCol)
        )
        Spacer(modifier = Modifier.width(6.dp))
        val lang = com.example.ui.theme.LocalAppLanguage.current
        Text(
            text = if (lang == com.example.ui.theme.AppLanguage.TH) status.labelTh else status.labelEn,
            color = accentCol,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CrystalPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accentColor.copy(alpha = 0.20f),
                        accentColor.copy(alpha = 0.08f)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.38f), shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = accentColor,
            fontFamily = ChillaxRoundedDisplayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CrystalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = true,
    enabled: Boolean = true,
    testTag: String = "crystal_button"
) {
    val shape = RoundedCornerShape(16.dp)
    val alphaFactor = if (enabled) 1f else 0.45f
    val bgBrush = if (isPrimary) {
        Brush.linearGradient(
            listOf(
                CrystalIceLight.copy(alpha = alphaFactor),
                CrystalIce.copy(alpha = alphaFactor),
                CrystalIceDark.copy(alpha = alphaFactor)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                CrystalGlassElevated.copy(alpha = 0.92f * alphaFactor),
                CrystalGlassWell.copy(alpha = 0.92f * alphaFactor)
            )
        )
    }

    val contentColor = if (isPrimary) TextOnCrystal else TextPrimary.copy(alpha = alphaFactor)
    val rimBrush = if (isPrimary) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.65f), CrystalIceLight.copy(alpha = 0.35f)))
    } else {
        Brush.linearGradient(listOf(SpecularHighlight.copy(alpha = 0.28f), CrystalRimBottom))
    }

    Box(
        modifier = modifier
            .testTag(testTag)
            .defaultMinSize(minHeight = 48.dp)
            .shadow(
                elevation = if (isPrimary && enabled) 12.dp else 4.dp,
                shape = shape,
                ambientColor = Color.Black,
                spotColor = if (isPrimary) CrystalIce.copy(alpha = 0.45f) else Color.Black
            )
            .clip(shape)
            .background(bgBrush)
            .border(1.dp, rimBrush, shape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = if (isPrimary) Color.White else CrystalIce),
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Refractive translucent crystal orb (upgraded from clay orb for atmospheric accent use).
 */
@Composable
fun FloatingClayOrb(
    baseColor: Color,
    sizeDp: Dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(sizeDp)) {
        if (size.minDimension <= 0f) return@Canvas
        val radius = (size.minDimension / 2f).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    baseColor.copy(alpha = 0.35f),
                    baseColor.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.32f, size.height * 0.28f),
                radius = radius
            ),
            radius = radius
        )
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.45f),
                    baseColor.copy(alpha = 0.25f),
                    Color.Transparent
                )
            ),
            radius = (radius - 1.dp.toPx()).coerceAtLeast(1f),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

data class BottomBarItem(
    val title: String,
    val iconEmoji: String,
    val testTag: String,
    val route: String = testTag,
    val selectedIcon: ImageVector? = null,
    val unselectedIcon: ImageVector? = null,
    val titleTh: String = title
)

/**
 * Floating Dark Obsidian Crystal Navigation Dock.
 * Clean Material vector iconography (no duplicate emoji clutter) with a faceted
 * prism-crystal center '+' capture button.
 */
@Composable
fun BottomNavigationBar(
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    items: List<BottomBarItem>,
    modifier: Modifier = Modifier,
    onOpenTrends: () -> Unit = {}
) {
    val lang = com.example.ui.theme.LocalAppLanguage.current
    val isTh = lang == com.example.ui.theme.AppLanguage.TH
    val dockShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("bottom_navigation_bar"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = dockShape,
                    ambientColor = Color.Black,
                    spotColor = CrystalIce.copy(alpha = 0.25f)
                )
                .clip(dockShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xF0111B30),
                            CrystalGlassDock
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(CrystalRimTop.copy(alpha = 0.55f), SpecularBorder, CrystalRimBottom)
                    ),
                    shape = dockShape
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (items.size >= 4) {
                StandardBottomTabCell(
                    item = items[0],
                    isSelected = selectedIndex == 0,
                    isTh = isTh,
                    onClick = { onTabSelected(0) },
                    modifier = Modifier.weight(1f)
                )
                StandardBottomTabCell(
                    item = items[2],
                    isSelected = selectedIndex == 2,
                    isTh = isTh,
                    onClick = { onTabSelected(2) },
                    modifier = Modifier.weight(1f)
                )

                // CENTER: Faceted Prism Crystal '+' Action Gem (AI Logger / Add Meal)
                val isAddSelected = selectedIndex == 1
                val centerShape = RoundedCornerShape(18.dp)
                Box(
                    modifier = Modifier
                        .weight(1.15f)
                        .padding(horizontal = 2.dp)
                        .testTag(items[1].testTag)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = CrystalIceLight),
                            onClick = { onTabSelected(1) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .shadow(
                                    elevation = if (isAddSelected) 16.dp else 10.dp,
                                    shape = centerShape,
                                    ambientColor = CrystalIce,
                                    spotColor = if (isAddSelected) EmeraldMist else CrystalIce
                                )
                                .clip(centerShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = if (isAddSelected) {
                                            listOf(CrystalIceLight, EmeraldMist, CrystalTeal)
                                        } else {
                                            listOf(CrystalIceLight, CrystalIce, CrystalIceDark)
                                        }
                                    )
                                )
                                .border(
                                    width = 1.25.dp,
                                    brush = Brush.linearGradient(
                                        listOf(Color.White.copy(alpha = 0.85f), CrystalIceLight.copy(alpha = 0.35f))
                                    ),
                                    shape = centerShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = if (isTh) "เพิ่มอาหาร" else "Add Meal",
                                tint = ObsidianDeep,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isTh) "บันทึก AI" else "AI Snap",
                            color = if (isAddSelected) EmeraldMist else CrystalIceLight,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                StandardBottomTabCell(
                    item = items[3],
                    isSelected = selectedIndex == 3,
                    isTh = isTh,
                    onClick = { onTabSelected(3) },
                    modifier = Modifier.weight(1f)
                )

                // 5th symmetric slot: Deep Insights / Trends Modal
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tab_trends")
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = CrystalIce),
                            onClick = onOpenTrends
                        )
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoGraph,
                            contentDescription = if (isTh) "อินไซต์" else "Insights",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (isTh) "อินไซต์" else "Insights",
                            color = TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                items.forEachIndexed { index, item ->
                    StandardBottomTabCell(
                        item = item,
                        isSelected = index == selectedIndex,
                        isTh = isTh,
                        onClick = { onTabSelected(index) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StandardBottomTabCell(
    item: BottomBarItem,
    isSelected: Boolean,
    isTh: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeBgColor by animateColorAsState(
        targetValue = if (isSelected) CrystalSheenIce else Color.Transparent,
        animationSpec = tween(220),
        label = "tab_bg"
    )
    val activeContentColor by animateColorAsState(
        targetValue = if (isSelected) CrystalIceLight else TextTertiary,
        animationSpec = tween(220),
        label = "tab_text"
    )
    val cellShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .padding(horizontal = 1.dp)
            .testTag(item.testTag)
            .clip(cellShape)
            .background(activeBgColor)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(CrystalIce.copy(alpha = 0.45f), CrystalIce.copy(alpha = 0.12f))
                        ),
                        shape = cellShape
                    )
                } else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = CrystalIce),
                onClick = onClick
            )
            .padding(horizontal = 2.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val vectorIcon = if (isSelected) item.selectedIcon else (item.unselectedIcon ?: item.selectedIcon)
            if (vectorIcon != null) {
                Icon(
                    imageVector = vectorIcon,
                    contentDescription = item.title,
                    tint = activeContentColor,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = item.iconEmoji,
                    fontSize = 16.sp
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = if (isTh) item.titleTh else item.title,
                color = activeContentColor,
                fontFamily = ChillaxRoundedDisplayFamily,
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CrystalFloatingBottomBar(
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    items: List<BottomBarItem>,
    modifier: Modifier = Modifier
) {
    BottomNavigationBar(
        selectedIndex = selectedIndex,
        onTabSelected = onTabSelected,
        items = items,
        modifier = modifier
    )
}
