package com.konnect.app.ui.screens.messages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon

/** A [Morph] between two Material shapes, frozen at [progress] (0 = start, 1 = end). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress, Path())
        // Material shapes are normalized to the unit square; scale them to the component.
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

/** Remembers a morph between [from] and [to]; drive [MorphShape] with an animated progress. */
@Composable
internal fun rememberMorph(from: RoundedPolygon, to: RoundedPolygon): Morph = remember(from, to) { Morph(from, to) }

/**
 * An empty-state illustration: a big expressive shape with [icon] on it, plus two smaller
 * floating shapes for depth.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShapeIllustration(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    main: RoundedPolygon = MaterialShapes.Cookie9Sided,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val c = MaterialTheme.colorScheme
    Box(modifier.size(size * 1.35f), contentAlignment = Alignment.Center) {
        Surface(
            shape = MaterialShapes.Clover4Leaf.toShape(),
            color = c.tertiaryContainer,
            modifier = Modifier.align(Alignment.TopEnd).size(size * 0.3f),
        ) {}
        Surface(
            shape = MaterialShapes.Sunny.toShape(),
            color = c.secondaryContainer,
            modifier = Modifier.align(Alignment.BottomStart).offset(y = (-size.value * 0.04f).dp).size(size * 0.24f),
        ) {}
        Surface(shape = main.toShape(), color = container, contentColor = content, modifier = Modifier.size(size)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(size * 0.42f)) }
        }
    }
}
