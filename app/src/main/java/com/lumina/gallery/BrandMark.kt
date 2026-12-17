package com.lumina.gallery

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    val dark = LocalLuminaDarkTheme.current
    val square = remember {
        PathParser().parsePathString("M35,28h38q7,0 7,7v38q0,7 -7,7h-38q-7,0 -7,-7v-38q0,-7 7,-7z").toPath()
    }
    val diamond = remember {
        PathParser().parsePathString("M49,21q5,-5 10,0l28,28q5,5 0,10l-28,28q-5,5 -10,0l-28,-28q-5,-5 0,-10z").toPath()
    }
    val star = remember {
        PathParser().parsePathString("M54,33l7,13 15,8 -15,7 -7,15 -7,-15 -15,-7 15,-8z").toPath()
    }
    val highlight = remember {
        PathParser().parsePathString("M54,43l4,7 7,4 -7,4 -4,7 -4,-7 -7,-4 7,-4z").toPath()
    }
    val angle = rememberInfiniteTransition(label = "Lumina logo").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 12_000, easing = LinearEasing)),
        label = "Outline rotation",
    )

    Canvas(modifier.clip(RoundedCornerShape(18.dp)).semantics {
        contentDescription = "Lumina logo"
        role = Role.Image
    }) {
        if (dark) drawRect(Color(0xFF171321))

        scale(size.width / 108f, size.height / 108f, pivot = Offset.Zero) {
            val pivot = Offset(54f, 54f)
            val rotation = angle.value
            rotate(rotation, pivot) {
                drawPath(square, LogoViolet, style = Stroke(width = 5f))
            }
            rotate(-rotation, pivot) {
                drawPath(diamond, Color(0xFFB66BEC), style = Stroke(width = 5f))
            }
            drawPath(star, Color(0xFFEF7BA7))
            drawPath(highlight, Color.White)
        }
    }
}
