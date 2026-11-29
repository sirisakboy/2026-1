package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberDial
import com.example.ui.theme.CharcoalGray
import com.example.ui.theme.CoolWhite
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.MutedMetal
import com.example.ui.theme.SpaceBlack
import kotlin.math.cos
import kotlin.math.sin

/**
 * A beautiful, highly polished Analog Instrument Gauge matching the custom-built tuner style.
 */
@Composable
fun AnalogGauge(
    value: Float,
    min: Float,
    max: Float,
    title: String,
    units: String,
    modifier: Modifier = Modifier,
    accentColor: Color = AmberDial,
    warningThreshold: Float = max * 0.85f,
    warningColor: Color = Color.Red
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val radius = size.minDimension / 2 - 12.dp.toPx()
            
            // 1. Dark Gauge Outer Frame Casing
            drawCircle(
                color = CharcoalGray,
                radius = radius + 8.dp.toPx(),
                center = center,
                style = Stroke(width = 4.dp.toPx())
            )
            drawCircle(
                color = SpaceBlack,
                radius = radius,
                center = center
            )
            
            // 2. Glowing Accent Underlay Shadow
            drawCircle(
                color = accentColor.copy(alpha = 0.08f),
                radius = radius - 6.dp.toPx(),
                center = center
            )

            // 3. Scale markings (ticks) from -225° to 45° (270 degree sweep)
            val startAngle = 135f
            val sweepAngle = 270f
            val totalTicks = 30
            
            for (i in 0..totalTicks) {
                val fraction = i.toFloat() / totalTicks
                val angleDeg = startAngle + fraction * sweepAngle
                val angleRad = Math.toRadians(angleDeg.toDouble())
                
                val valAtTick = min + fraction * (max - min)
                val isMajor = i % 5 == 0
                val tickColor = if (valAtTick >= warningThreshold) warningColor else MutedMetal
                val tickLen = if (isMajor) 14.dp.toPx() else 8.dp.toPx()
                val tickWidth = if (isMajor) 3.dp.toPx() else 1.5.dp.toPx()
                
                val innerPt = Offset(
                    (center.x + (radius - tickLen) * cos(angleRad)).toFloat(),
                    (center.y + (radius - tickLen) * sin(angleRad)).toFloat()
                )
                val outerPt = Offset(
                    (center.x + radius * cos(angleRad)).toFloat(),
                    (center.y + radius * sin(angleRad)).toFloat()
                )
                
                drawLine(
                    color = tickColor,
                    start = innerPt,
                    end = outerPt,
                    strokeWidth = tickWidth
                )
            }

            // 4. Color Range Highlight Arcs
            val warningFrac = (warningThreshold - min) / (max - min)
            val normalSweep = sweepAngle * warningFrac
            val warningSweep = sweepAngle * (1f - warningFrac)
            
            drawArc(
                color = accentColor.copy(alpha = 0.4f),
                startAngle = startAngle,
                sweepAngle = normalSweep,
                useCenter = false,
                style = Stroke(width = 3.dp.toPx()),
                topLeft = Offset(center.x - radius + 4.dp.toPx(), center.y - radius + 4.dp.toPx()),
                size = Size((radius - 4.dp.toPx()) * 2, (radius - 4.dp.toPx()) * 2)
            )
            drawArc(
                color = warningColor.copy(alpha = 0.6f),
                startAngle = startAngle + normalSweep,
                sweepAngle = warningSweep,
                useCenter = false,
                style = Stroke(width = 3.dp.toPx()),
                topLeft = Offset(center.x - radius + 4.dp.toPx(), center.y - radius + 4.dp.toPx()),
                size = Size((radius - 4.dp.toPx()) * 2, (radius - 4.dp.toPx()) * 2)
            )

            // 5. Calculate Dial Pointer Position
            val valueFraction = ((value - min) / (max - min)).coerceIn(0f, 1f)
            val pointerAngle = startAngle + valueFraction * sweepAngle
            val pointerRad = Math.toRadians(pointerAngle.toDouble())
            
            // Pointer needle line
            val needleLength = radius - 20.dp.toPx()
            val needleEnd = Offset(
                (center.x + needleLength * cos(pointerRad)).toFloat(),
                (center.y + needleLength * sin(pointerRad)).toFloat()
            )
            
            // Needle tail
            val needleTail = Offset(
                (center.x - 18.dp.toPx() * cos(pointerRad)).toFloat(),
                (center.y - 18.dp.toPx() * sin(pointerRad)).toFloat()
            )

            // Draw Pointer needle with glowing outline
            drawLine(
                color = if (value >= warningThreshold) warningColor else accentColor,
                start = needleTail,
                end = needleEnd,
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            
            // Central Hub Rivet
            drawCircle(
                color = if (value >= warningThreshold) warningColor else accentColor,
                radius = 10.dp.toPx(),
                center = center
            )
            drawCircle(
                color = SpaceBlack,
                radius = 4.dp.toPx(),
                center = center
            )
        }
        
        // 6. Text labels superimposed at the bottom inside the dial area
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
        ) {
            Text(
                text = title,
                color = MutedMetal,
                fontSize = 10.sp,
                letterSpacing = 1.sp
            )
            Text(
                text = "%.1f".format(value) + if (units.isNotEmpty()) " $units" else "",
                color = CoolWhite,
                fontSize = 16.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
        }
    }
}

/**
 * Custom scrolling real-time graphs for various sensors (like fuel ratios, knock pressures, or battery).
 */
@Composable
fun RealtimeMonitorChart(
    historicalData: List<Float>,
    minVal: Float,
    maxVal: Float,
    title: String,
    accentColor: Color = CyberBlue,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(SpaceBlack, RoundedCornerShape(8.dp))
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = CoolWhite,
                    fontSize = 12.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
                Text(
                    text = if (historicalData.isNotEmpty()) "%.1f".format(historicalData.last()) else "N/A",
                    color = accentColor,
                    fontSize = 12.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Canvas(modifier = Modifier.fillMaxSize().weight(1f)) {
                val gridLines = 4
                val cellHeight = size.height / (gridLines + 1)
                
                // Draw Horizontal Grids
                for (i in 0..gridLines) {
                    val y = cellHeight * (i + 1)
                    drawLine(
                        color = CharcoalGray,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }

                if (historicalData.size >= 2) {
                    val path = Path()
                    val totalPoints = historicalData.size
                    val stepX = size.width / (totalPoints - 1)
                    
                    val valueRange = if (maxVal == minVal) 1f else maxVal - minVal
                    
                    for (i in 0 until totalPoints) {
                        val v = historicalData[i]
                        val fraction = (v - minVal) / valueRange
                        val clampedFraction = fraction.coerceIn(0f, 1f)
                        val x = i * stepX
                        val y = size.height - (clampedFraction * size.height)
                        
                        if (i == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }
                    
                    // Render line with custom glowing strip
                    drawPath(
                        path = path,
                        color = accentColor,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    
                    // Render layered shadow below
                    val fillPath = Path().apply {
                        addPath(path)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.15f), Transparent)
                        )
                    )
                } else {
                    // Empty sweep line helper
                    drawLine(
                        color = MutedMetal.copy(alpha = 0.2f),
                        start = Offset(0f, size.height / 2),
                        end = Offset(size.width, size.height / 2),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    )
                }
            }
        }
    }
}

private val Transparent = Color(0x00000000)
