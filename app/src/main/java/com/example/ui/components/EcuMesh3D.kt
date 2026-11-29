package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberDial
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.DeepPurple
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun EcuMesh3D(
    workingMap: Array<FloatArray>,
    rpmAxis: FloatArray,
    tpsAxis: FloatArray,
    modifier: Modifier = Modifier,
    isBilinearSmoothMode: Boolean = false
) {
    // Rotation states
    var yaw by remember { mutableStateOf(-0.6f) } // horizontal rotation
    var pitch by remember { mutableStateOf(0.7f) } // vertical tilt
    var zoomScale by remember { mutableStateOf(1f) }

    // Math definition helper
    val rows = 8
    val cols = 9

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yaw += dragAmount.x * 0.007f
                    pitch += dragAmount.y * 0.007f
                    // clamp pitch to avoid flipping over
                    pitch = pitch.coerceIn(0.1f, 1.4f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val centerX = width / 2
            val centerY = height * 0.55f

            // Normalized projection helpers
            val maxGridValue = 16f
            val scaleX = width * 0.18f * zoomScale
            val scaleZ = width * 0.18f * zoomScale
            val scaleY = height * 0.22f * zoomScale // Elevation height

            // Form segments (Painter's algorithm: sort quads back-to-front based on perspective depth)
            // Points definition: we project rows x cols
            class Point3D(val r: Int, val c: Int, val x3d: Float, val y3d: Float, val z3d: Float) {
                var rotatedX = 0f
                var rotatedY = 0f
                var rotatedZ = 0f
                var projectedX = 0f
                var projectedY = 0f
                var depth = 0f

                fun computeProjection() {
                    // Rotate on Yaw (around Y axis)
                    val rx = x3d * cos(yaw) - z3d * sin(yaw)
                    val rz = x3d * sin(yaw) + z3d * cos(yaw)

                    // Rotate on Pitch (around X axis)
                    val ry = y3d * cos(pitch) - rz * sin(pitch)
                    val rzNew = y3d * sin(pitch) + rz * cos(pitch)

                    rotatedX = rx
                    rotatedY = ry
                    rotatedZ = rzNew

                    // Simple perspective division (depth translation)
                    val cameraDistance = 4.0f
                    val perspectiveFactor = cameraDistance / (cameraDistance + rotatedZ)
                    
                    projectedX = centerX + rotatedX * scaleX * perspectiveFactor
                    projectedY = centerY - rotatedY * scaleY * perspectiveFactor // Invert Y for Screen coords
                    depth = rzNew // Back-to-front depth check pointer
                }
            }

            val points = Array(rows) { r ->
                Array(cols) { c ->
                    // Center values around 0,0
                    val nx = (c - 4f) / 4f // -1 to 1
                    val nz = (r - 3.5f) / 3.5f // -1 to 1
                    
                    // Simple bilinear check if smooth values requested
                    val baseVal = workingMap[r][c]
                    val ny = baseVal / maxGridValue // 0 to 1
                    
                    Point3D(r, c, nx, ny, nz).apply { computeProjection() }
                }
            }

            // Define Quads
            class Quad(
                val r: Int, val c: Int,
                val p00: Point3D, val p10: Point3D,
                val p11: Point3D, val p01: Point3D
            ) {
                val averageDepth: Float
                    get() = (p00.depth + p10.depth + p11.depth + p01.depth) / 4f
            }

            val quadsList = mutableListOf<Quad>()
            for (r in 0 until rows - 1) {
                for (c in 0 until cols - 1) {
                    quadsList.add(
                        Quad(
                            r, c,
                            points[r][c],
                            points[r + 1][c],
                            points[r + 1][c + 1],
                            points[r][c + 1]
                        )
                    )
                }
            }

            // Sort quads back to front (largest depth is further back/drawn first, so values closer overlap them correctly)
            quadsList.sortByDescending { it.averageDepth }

            // Draw quads back to front
            quadsList.forEach { q ->
                val path = Path().apply {
                    moveTo(q.p00.projectedX, q.p00.projectedY)
                    lineTo(q.p10.projectedX, q.p10.projectedY)
                    lineTo(q.p11.projectedX, q.p11.projectedY)
                    lineTo(q.p01.projectedX, q.p01.projectedY)
                    close()
                }

                // 1. Shading: Heat map color according to physical map height
                val heightFraction = ((workingMap[q.r][q.c] + workingMap[q.r + 1][q.c + 1]) / 2f / maxGridValue).coerceIn(0f, 1f)
                
                // Thermal Color stops: neon blue -> purple -> magenta -> orange highlights
                val cellColor = when {
                    heightFraction < 0.28f -> {
                        val seg = heightFraction / 0.28f
                        lerpColor(Color(0xFF03A9F4), DeepPurple, seg)
                    }
                    heightFraction < 0.65f -> {
                        val seg = (heightFraction - 0.28f) / 0.37f
                        lerpColor(DeepPurple, Color(0xFFFF00D4), seg)
                    }
                    else -> {
                        val seg = (heightFraction - 0.65f) / 0.35f
                        lerpColor(Color(0xFFFF00D4), AmberDial, seg)
                    }
                }

                // Shading fill
                drawPath(
                    path = path,
                    color = cellColor.copy(alpha = 0.65f)
                )

                // 2. Rectangular Lattice Wireframe Overlays (Pink-purple highlights)
                // We draw the outline of each quad sector to maintain high visibility mesh
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.2f),
                    style = Stroke(width = 0.8.dp.toPx())
                )
            }

            // Draw clean structural axis bars at the base
            if (points.isNotEmpty()) {
                val origin = points[0][0]
                val endCol = points[0][cols - 1]
                val endRow = points[rows - 1][0]

                // RPM Axis (Bottom Left -> Right)
                drawLine(
                    color = CyberBlue,
                    start = Offset(origin.projectedX, origin.projectedY),
                    end = Offset(endCol.projectedX, endCol.projectedY),
                    strokeWidth = 2.dp.toPx()
                )

                // TPS Axis (Bottom Left -> Top)
                drawLine(
                    color = AmberDial,
                    start = Offset(origin.projectedX, origin.projectedY),
                    end = Offset(endRow.projectedX, endRow.projectedY),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + f * (end.red - start.red),
        green = start.green + f * (end.green - start.green),
        blue = start.blue + f * (end.blue - start.blue),
        alpha = start.alpha + f * (end.alpha - start.alpha)
    )
}
