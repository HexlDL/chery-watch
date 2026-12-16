package com.hexl.chery.watch.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/** 手表端自绘线性图标，避免为十几个图标引入整套图标库，也与手机端 LineIcon 风格统一。 */
enum class WatchIcon {
    AC, TAILGATE, CAR, LOCK, UNLOCK, WINDOW, BOLT,
    REFRESH, PLUS, MINUS, POWER, CHEVRON_RIGHT,
    CHECK, CLOSE, WARNING, INFO
}

@Composable
fun WatchIconView(
    icon: WatchIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Float = 1.9f
) {
    Canvas(modifier) {
        val s = size.minDimension / 24f
        val sw = strokeWidth * s
        val center = Offset(12f * s, 12f * s)

        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = strokeWidth) {
            drawLine(
                color = tint,
                start = Offset(x1 * s, y1 * s),
                end = Offset(x2 * s, y2 * s),
                strokeWidth = width * s,
                cap = StrokeCap.Round
            )
        }

        fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, fill: Boolean = false) {
            val topLeft = Offset(l * s, t * s)
            val size = Size((r - l) * s, (b - t) * s)
            val corner = CornerRadius(rad * s, rad * s)
            if (fill) drawRoundRect(tint, topLeft, size, corner)
            else drawRoundRect(tint, topLeft, size, corner, style = Stroke(sw))
        }

        fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) {
            if (fill) drawCircle(tint, r * s, Offset(cx * s, cy * s))
            else drawCircle(tint, r * s, Offset(cx * s, cy * s), style = Stroke(sw))
        }

        fun arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) {
            drawArc(
                color = tint,
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(l * s, t * s),
                size = Size((r - l) * s, (b - t) * s),
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }

        fun strokePath(build: Path.() -> Unit) {
            val path = Path().apply { build() }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        fun carBody() {
            strokePath {
                moveTo(3.3f * s, 15.7f * s)
                lineTo(3.3f * s, 12.9f * s)
                quadraticTo(3.6f * s, 11.6f * s, 5.2f * s, 11.2f * s)
                lineTo(7.4f * s, 7.0f * s)
                quadraticTo(8.0f * s, 5.9f * s, 9.2f * s, 5.9f * s)
                lineTo(13.9f * s, 5.9f * s)
                quadraticTo(15.0f * s, 5.9f * s, 15.6f * s, 7.0f * s)
                lineTo(17.6f * s, 11.2f * s)
                lineTo(19.0f * s, 11.2f * s)
                quadraticTo(20.5f * s, 11.4f * s, 20.5f * s, 12.8f * s)
                lineTo(20.5f * s, 15.7f * s)
                moveTo(3.4f * s, 15.7f * s)
                lineTo(20.4f * s, 15.7f * s)
            }
            circle(7.7f, 15.8f, 1.9f)
            circle(16.3f, 15.8f, 1.9f)
        }

        when (icon) {
            WatchIcon.AC -> {
                // 六瓣雪花：三条主轴 + 每端两组 V 形分支
                val radius = 8.8f
                val branchBase = 4.9f
                val branchLen = 2.5f
                val branchSpread = 2.1f
                for (i in 0 until 3) {
                    val angle = Math.toRadians((i * 60).toDouble())
                    val dx = cos(angle).toFloat()
                    val dy = sin(angle).toFloat()
                    val px = -dy
                    val py = dx
                    line(12f - dx * radius, 12f - dy * radius, 12f + dx * radius, 12f + dy * radius)
                    for (sign in intArrayOf(-1, 1)) {
                        val bx = 12f + dx * branchBase * sign
                        val by = 12f + dy * branchBase * sign
                        val tipX = bx + dx * branchLen * sign
                        val tipY = by + dy * branchLen * sign
                        line(bx, by, tipX + px * branchSpread, tipY + py * branchSpread)
                        line(bx, by, tipX - px * branchSpread, tipY - py * branchSpread)
                    }
                }
            }

            WatchIcon.TAILGATE -> {
                carBody()
                // 掀起的尾门
                line(17.5f, 11.0f, 21.3f, 5.3f, width = 2.2f)
            }

            WatchIcon.CAR -> carBody()

            WatchIcon.LOCK -> {
                rrect(5.8f, 10.8f, 18.2f, 20.0f, 3.0f)
                strokePath {
                    moveTo(8.4f * s, 10.8f * s)
                    lineTo(8.4f * s, 8.4f * s)
                    cubicTo(8.4f * s, 6.4f * s, 10.0f * s, 4.9f * s, 12.0f * s, 4.9f * s)
                    cubicTo(14.0f * s, 4.9f * s, 15.6f * s, 6.4f * s, 15.6f * s, 8.4f * s)
                    lineTo(15.6f * s, 10.8f * s)
                }
                circle(12f, 15.0f, 1.25f, fill = true)
                line(12f, 15.4f, 12f, 17.3f)
            }

            WatchIcon.UNLOCK -> {
                rrect(5.8f, 10.8f, 18.2f, 20.0f, 3.0f)
                strokePath {
                    moveTo(15.6f * s, 10.8f * s)
                    lineTo(15.6f * s, 8.4f * s)
                    cubicTo(15.6f * s, 6.4f * s, 14.0f * s, 4.9f * s, 12.0f * s, 4.9f * s)
                    cubicTo(10.2f * s, 4.9f * s, 8.7f * s, 6.1f * s, 8.4f * s, 7.8f * s)
                }
                circle(12f, 15.0f, 1.25f, fill = true)
                line(12f, 15.4f, 12f, 17.3f)
            }

            WatchIcon.WINDOW -> {
                rrect(3.8f, 5.4f, 11.3f, 16.6f, 2.4f)
                rrect(12.7f, 5.4f, 20.2f, 16.6f, 2.4f)
                line(6.2f, 18.9f, 17.8f, 18.9f)
            }

            WatchIcon.BOLT -> {
                val path = Path().apply {
                    moveTo(13.6f * s, 2.9f * s)
                    lineTo(5.9f * s, 13.1f * s)
                    lineTo(11.2f * s, 13.1f * s)
                    lineTo(10.3f * s, 21.1f * s)
                    lineTo(18.2f * s, 10.7f * s)
                    lineTo(12.9f * s, 10.7f * s)
                    close()
                }
                drawPath(path, tint)
            }

            WatchIcon.REFRESH -> {
                arc(4.4f, 4.4f, 19.6f, 19.6f, -58f, 296f)
                // 箭头位于左上缺口处，顺切线指向右上
                val angle = Math.toRadians(238.0)
                val px = 12f + 7.6f * cos(angle).toFloat()
                val py = 12f + 7.6f * sin(angle).toFloat()
                val tx = -sin(angle).toFloat()
                val ty = cos(angle).toFloat()
                fun rotated(deg: Double): Pair<Float, Float> {
                    val r = Math.toRadians(deg)
                    val rx = tx * cos(r).toFloat() - ty * sin(r).toFloat()
                    val ry = tx * sin(r).toFloat() + ty * cos(r).toFloat()
                    return rx to ry
                }
                val (ax, ay) = rotated(145.0)
                val (bx, by) = rotated(-145.0)
                line(px, py, px + ax * 3.4f, py + ay * 3.4f)
                line(px, py, px + bx * 3.4f, py + by * 3.4f)
            }

            WatchIcon.PLUS -> {
                line(5.5f, 12f, 18.5f, 12f, width = 2.1f)
                line(12f, 5.5f, 12f, 18.5f, width = 2.1f)
            }

            WatchIcon.MINUS -> line(5.5f, 12f, 18.5f, 12f, width = 2.1f)

            WatchIcon.POWER -> {
                arc(4.6f, 4.6f, 19.4f, 19.4f, -56f, 292f)
                line(12f, 3.2f, 12f, 11.4f, width = 2.1f)
            }

            WatchIcon.CHEVRON_RIGHT -> strokePath {
                moveTo(9.6f * s, 6.0f * s)
                lineTo(15.6f * s, 12.0f * s)
                lineTo(9.6f * s, 18.0f * s)
            }

            WatchIcon.CHECK -> strokePath {
                moveTo(5.2f * s, 12.6f * s)
                lineTo(9.9f * s, 17.2f * s)
                lineTo(18.8f * s, 7.4f * s)
            }

            WatchIcon.CLOSE -> {
                line(6.6f, 6.6f, 17.4f, 17.4f, width = 2.1f)
                line(17.4f, 6.6f, 6.6f, 17.4f, width = 2.1f)
            }

            WatchIcon.WARNING -> {
                strokePath {
                    moveTo(12f * s, 4.0f * s)
                    lineTo(21.0f * s, 19.6f * s)
                    lineTo(3.0f * s, 19.6f * s)
                    close()
                }
                line(12f, 9.4f, 12f, 14.0f)
                circle(12f, 16.8f, 0.95f, fill = true)
            }

            WatchIcon.INFO -> {
                circle(12f, 12f, 8.6f)
                circle(12f, 8.2f, 0.95f, fill = true)
                line(12f, 11.0f, 12f, 16.2f)
            }
        }
    }
}

/** 画布上直接使用的小型弧线箭头（供加载动画复用）。 */
fun DrawScope.drawOrbitArc(
    color: Color,
    strokeWidth: Float,
    startAngle: Float,
    sweepAngle: Float,
    inset: Float
) {
    drawArc(
        color = color,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2, size.height - inset * 2),
        style = Stroke(strokeWidth, cap = StrokeCap.Round)
    )
}
