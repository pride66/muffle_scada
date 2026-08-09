package com.muffle.scada.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.muffle.scada.data.ChartPoint

private val ColorFact = Color(0xFFE74C3C)
private val ColorSet = Color(0xFF2ECC71)
private val ColorGrid = Color(0x33445566)
private val ColorBg = Color(0xFF0F1A24)

@Composable
fun TempChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(ColorFact, "Факт")
            LegendDot(ColorSet, "Уставка", Modifier.padding(start = 16.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ColorBg, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            if (points.size < 2) {
                Text(
                    "Ожидание данных…",
                    color = Color(0xFF8899AA),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val minT = (points.minOf { minOf(it.currentT, it.setT) } - 10f)
                        .coerceAtLeast(0f)
                    val maxT = (points.maxOf { maxOf(it.currentT, it.setT) } + 10f)
                        .coerceAtLeast(minT + 20f)
                    val span = maxT - minT

                    // сетка
                    for (i in 0..4) {
                        val y = h * i / 4f
                        drawLine(ColorGrid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }

                    fun yOf(t: Float): Float = h - ((t - minT) / span) * h
                    fun xOf(i: Int): Float =
                        if (points.size == 1) 0f else w * i / (points.size - 1).toFloat()

                    val setPath = Path()
                    val factPath = Path()
                    points.forEachIndexed { i, p ->
                        val x = xOf(i)
                        val ys = yOf(p.setT)
                        val yf = yOf(p.currentT)
                        if (i == 0) {
                            setPath.moveTo(x, ys)
                            factPath.moveTo(x, yf)
                        } else {
                            setPath.lineTo(x, ys)
                            factPath.lineTo(x, yf)
                        }
                    }
                    drawPath(setPath, ColorSet, style = Stroke(width = 3f, cap = StrokeCap.Round))
                    drawPath(factPath, ColorFact, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .padding(end = 6.dp)
                .size(10.dp)
                .background(color, CircleShape)
        )
        Text(label, color = Color(0xFFDDE6EF), style = MaterialTheme.typography.labelLarge)
    }
}
