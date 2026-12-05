package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.location.RoutePoint
import com.example.data.weather.WeatherCondition
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitBackground
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitCyan
import com.example.ui.theme.CockpitGreen
import com.example.ui.theme.CockpitRed
import com.example.ui.theme.CockpitSurfaceTranslucent
import com.example.ui.theme.CockpitTextMuted
import com.example.ui.theme.CockpitTextPrimary
import com.example.ui.theme.CockpitTextSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun GlassCockpitCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CockpitBorder,
    backgroundColor: Color = CockpitSurfaceTranslucent,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 2.dp
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 2.dp
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun RadialSpeedometerHero(
    speedKmh: Double,
    socPercent: Int?,
    powerWatts: Double?,
    isConnectedOrSimulated: Boolean,
    modifier: Modifier = Modifier
) {
    val targetSoc = (socPercent ?: 0).coerceIn(0, 100) / 100f
    val animatedSoc by animateFloatAsState(
        targetValue = targetSoc,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "soc_arc"
    )

    val maxDisplayWatts = 2400.0
    val targetPowerRatio = ((abs(powerWatts ?: 0.0)) / maxDisplayWatts).toFloat().coerceIn(0f, 1f)
    val animatedPower by animateFloatAsState(
        targetValue = targetPowerRatio,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "power_arc"
    )

    val socColor = when {
        !isConnectedOrSimulated -> CockpitTextMuted
        (socPercent ?: 0) <= 15 -> CockpitRed
        (socPercent ?: 0) <= 35 -> CockpitAmber
        else -> CockpitCyan
    }

    val powerColor = when {
        powerWatts == null -> CockpitTextMuted
        powerWatts > 15.0 -> CockpitGreen // Regen braking
        abs(powerWatts) > 1600.0 -> CockpitRed
        abs(powerWatts) > 950.0 -> CockpitAmber
        else -> CockpitCyan
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val diameter = min(size.width, size.height) * 0.90f
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f
            )
            val arcSize = Size(diameter, diameter)
            val startAngle = 150f
            val totalSweep = 240f
            val outerStrokeWidth = diameter * 0.055f

            // Subtle ambient radial glow behind center
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(socColor.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = diameter * 0.52f
                ),
                radius = diameter * 0.52f,
                center = Offset(size.width / 2f, size.height / 2f)
            )

            // Outer SOC track
            drawArc(
                color = CockpitBorder.copy(alpha = 0.65f),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = outerStrokeWidth, cap = StrokeCap.Round)
            )

            // Outer SOC progress arc
            if (animatedSoc > 0.005f) {
                drawArc(
                    color = socColor,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedSoc,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = outerStrokeWidth, cap = StrokeCap.Round)
                )

                // Glowing tip indicator on SOC arc
                val tipAngleRad = ((startAngle + totalSweep * animatedSoc) * PI / 180.0).toFloat()
                val radius = diameter / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val tipOffset = Offset(
                    x = center.x + radius * cos(tipAngleRad),
                    y = center.y + radius * sin(tipAngleRad)
                )
                drawCircle(
                    color = socColor.copy(alpha = 0.35f),
                    radius = outerStrokeWidth * 0.95f,
                    center = tipOffset
                )
                drawCircle(
                    color = CockpitTextPrimary,
                    radius = outerStrokeWidth * 0.36f,
                    center = tipOffset
                )
            }

            // Inner Wattage arc
            val innerInset = outerStrokeWidth * 1.9f
            val innerDiameter = (diameter - innerInset * 2f).coerceAtLeast(10f)
            val innerTopLeft = Offset(
                x = (size.width - innerDiameter) / 2f,
                y = (size.height - innerDiameter) / 2f
            )
            val innerSize = Size(innerDiameter, innerDiameter)
            val innerStrokeWidth = outerStrokeWidth * 0.42f

            drawArc(
                color = CockpitBorder.copy(alpha = 0.4f),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = innerStrokeWidth, cap = StrokeCap.Round)
            )

            if (animatedPower > 0.005f) {
                drawArc(
                    color = powerColor,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedPower,
                    useCenter = false,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    style = Stroke(width = innerStrokeWidth, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = String.format(Locale.US, "%.1f", speedKmh),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 64.sp,
                    lineHeight = 66.sp
                ),
                color = CockpitTextPrimary
            )
            Text(
                text = "km/h",
                style = MaterialTheme.typography.labelMedium,
                color = CockpitTextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // SOC Pill
                Surface(
                    shape = RoundedCornerShape(50),
                    color = socColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, socColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (socPercent != null) "SOC $socPercent%" else "SOC --%",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = socColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                // Real-time Wattage Pill (V * A)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = powerColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, powerColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ElectricBolt,
                            contentDescription = "Instantaneous Power",
                            tint = powerColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        val wattLabel = when {
                            powerWatts == null -> "-- W"
                            powerWatts > 15.0 -> String.format(Locale.US, "+%.0f W", powerWatts)
                            else -> String.format(Locale.US, "%.0f W", powerWatts)
                        }
                        Text(
                            text = wattLabel,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = powerColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BreadcrumbMiniMapCanvas(
    routePoints: List<RoutePoint>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitBackground)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle telemetry radar grid
            val stepX = size.width / 6f
            val stepY = size.height / 4f
            for (i in 1..5) {
                drawLine(
                    color = CockpitBorder.copy(alpha = 0.35f),
                    start = Offset(stepX * i, 0f),
                    end = Offset(stepX * i, size.height),
                    strokeWidth = 1f
                )
            }
            for (j in 1..3) {
                drawLine(
                    color = CockpitBorder.copy(alpha = 0.35f),
                    start = Offset(0f, stepY * j),
                    end = Offset(size.width, stepY * j),
                    strokeWidth = 1f
                )
            }

            if (routePoints.isEmpty()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = CockpitCyan.copy(alpha = 0.14f),
                    radius = min(size.width, size.height) * 0.28f,
                    center = center
                )
                drawCircle(
                    color = CockpitCyan,
                    radius = 6f,
                    center = center
                )
                return@Canvas
            }

            val minLat = routePoints.minOf { it.latitude }
            val maxLat = routePoints.maxOf { it.latitude }
            val minLon = routePoints.minOf { it.longitude }
            val maxLon = routePoints.maxOf { it.longitude }

            val latSpan = (maxLat - minLat).coerceAtLeast(0.0005)
            val lonSpan = (maxLon - minLon).coerceAtLeast(0.0005)
            val padding = 20f
            val drawW = (size.width - padding * 2f).coerceAtLeast(1f)
            val drawH = (size.height - padding * 2f).coerceAtLeast(1f)

            fun toOffset(p: RoutePoint): Offset {
                val nx = ((p.longitude - minLon) / lonSpan).toFloat()
                val ny = 1f - ((p.latitude - minLat) / latSpan).toFloat()
                return Offset(padding + nx * drawW, padding + ny * drawH)
            }

            if (routePoints.size >= 2) {
                val path = Path()
                val first = toOffset(routePoints.first())
                path.moveTo(first.x, first.y)
                for (i in 1 until routePoints.size) {
                    val pt = toOffset(routePoints[i])
                    path.lineTo(pt.x, pt.y)
                }
                drawPath(
                    path = path,
                    color = CockpitCyan.copy(alpha = 0.30f),
                    style = Stroke(width = 10f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = path,
                    color = CockpitCyan,
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )

                drawCircle(
                    color = CockpitAmber,
                    radius = 5f,
                    center = first
                )
            }

            val currentPt = toOffset(routePoints.last())
            drawCircle(
                color = CockpitCyan.copy(alpha = 0.24f),
                radius = 18f,
                center = currentPt
            )
            drawCircle(
                color = CockpitTextPrimary,
                radius = 6f,
                center = currentPt
            )
        }
    }
}

fun weatherConditionIcon(condition: WeatherCondition): ImageVector {
    return when (condition) {
        WeatherCondition.CLEAR -> Icons.Filled.WbSunny
        WeatherCondition.PARTLY_CLOUDY -> Icons.Filled.WbCloudy
        WeatherCondition.CLOUDY -> Icons.Filled.Cloud
        WeatherCondition.FOG -> Icons.Filled.Cloud
        WeatherCondition.DRIZZLE -> Icons.Filled.Grain
        WeatherCondition.RAIN -> Icons.Filled.WaterDrop
        WeatherCondition.SNOW -> Icons.Filled.AcUnit
        WeatherCondition.THUNDERSTORM -> Icons.Filled.Thunderstorm
    }
}

@Composable
fun ConnectionDot(
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color)
    )
}
