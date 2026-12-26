package com.project1.psira

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sleek, 60fps Brick Breaker Pro Canvas View.
 * Finger-drag anywhere horizontally to glide the paddle, tap to launch,
 * chain bomb bricks, and catch power-up capsules (Wide, Multi-Ball, Shield).
 */
class BrickBreakerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val engine = BrickBreakerEngine()

    var onScoreChanged: ((Int) -> Unit)? = null
    var onGameOver: ((finalScore: Int, waveReached: Int) -> Unit)? = null

    private data class Spark(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        val size: Float,
        val color: Int,
        val startMs: Long,
        val durationMs: Long = 380L
    )

    private data class ShockRing(
        val x: Float,
        val y: Float,
        val color: Int,
        val startMs: Long
    )

    private val brickColors = intArrayOf(
        Color.parseColor("#38BDF8"), // 0: Sky Cyan
        Color.parseColor("#818CF8"), // 1: Indigo
        Color.parseColor("#34D399"), // 2: Emerald
        Color.parseColor("#FBBF24"), // 3: Amber (2 HP)
        Color.parseColor("#FB7185"), // 4: Coral Rose (Bomb)
        Color.parseColor("#C084FC")  // 5: Violet (3+ HP)
    )

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    // Arena mapping (logical 1000 x 1380 -> arenaRect)
    private val arenaRect = RectF()
    private val restartBtnRect = RectF()
    private var scale = 1f

    private var isRunning = false
    private var lastFrameMs = 0L
    private var bannerText: String? = null
    private var bannerStartMs = 0L

    private val sparks = mutableListOf<Spark>()
    private val rings = mutableListOf<ShockRing>()

    // Paints
    private val arenaBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0B1220")
        style = Paint.Style.FILL
    }
    private val arenaStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val gridDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#162033")
        style = Paint.Style.FILL
    }
    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = dp(11.5f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val brickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val brickSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(65, 255, 255, 255)
        style = Paint.Style.FILL
    }
    private val brickStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.25f)
    }
    private val paddlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2E8F0")
        style = Paint.Style.FILL
    }
    private val paddleCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        style = Paint.Style.FILL
    }
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F8FAFC")
        style = Paint.Style.FILL
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val shieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34D399")
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
    }
    private val powerUpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val powerUpTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#080D1A")
        textSize = dp(10f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val overlayDimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 6, 10, 20)
        style = Paint.Style.FILL
    }
    private val modalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#111827")
        style = Paint.Style.FILL
    }
    private val modalStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#334155")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.25f)
    }
    private val titleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val tmpRect = RectF()
    private val tmpRect2 = RectF()

    private val frameLoop = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastFrameMs).coerceIn(4L, 40L)) / 1000f
            lastFrameMs = now

            val events = engine.step(dt)
            handleStepEvents(events, now)

            // Update visual sparks
            val sparkIter = sparks.iterator()
            while (sparkIter.hasNext()) {
                val s = sparkIter.next()
                if (now - s.startMs >= s.durationMs) {
                    sparkIter.remove()
                } else {
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                }
            }
            rings.removeAll { now - it.startMs >= 340L }
            if (bannerText != null && now - bannerStartMs >= 1300L) {
                bannerText = null
            }

            invalidate()
            postOnAnimation(this)
        }
    }

    private fun handleStepEvents(events: BrickBreakerEngine.StepEvents, now: Long) {
        if (events.impacts.isNotEmpty() || events.collectedPowerUps.isNotEmpty() || events.waveCleared != null) {
            onScoreChanged?.invoke(engine.score)
        }

        for (impact in events.impacts) {
            val color = brickColors[impact.colorIndex % brickColors.size]
            val count = if (impact.destroyed) 6 else 3
            repeat(count) {
                val angle = Random.nextFloat() * (Math.PI * 2.0).toFloat()
                val spd = 120f + Random.nextFloat() * 240f
                sparks.add(
                    Spark(
                        x = impact.x,
                        y = impact.y,
                        vx = cos(angle) * spd,
                        vy = sin(angle) * spd,
                        size = if (impact.destroyed) 8f else 5f,
                        color = color,
                        startMs = now
                    )
                )
            }
            if (impact.wasBomb) {
                rings.add(ShockRing(impact.x, impact.y, Color.parseColor("#FB7185"), now))
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                UiSoundManager.play(context, UiSoundManager.UiSound.GAME_CLEAR)
            } else if (impact.destroyed) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                UiSoundManager.play(context, UiSoundManager.UiSound.GAME_POP)
            }
        }

        if (events.collectedPowerUps.isNotEmpty()) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            UiSoundManager.play(context, UiSoundManager.UiSound.TOGGLE_ON)
        }

        if (events.waveCleared != null) {
            bannerText = "WAVE ${engine.wave}"
            bannerStartMs = now
            UiSoundManager.play(context, UiSoundManager.UiSound.GAME_CLEAR)
        }

        if (events.gameOver) {
            UiSoundManager.play(context, UiSoundManager.UiSound.GAME_OVER)
            onGameOver?.invoke(engine.score, engine.wave)
        }
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        lastFrameMs = SystemClock.uptimeMillis()
        removeCallbacks(frameLoop)
        postOnAnimation(frameLoop)
    }

    fun pause() {
        isRunning = false
        removeCallbacks(frameLoop)
    }

    fun resetGame() {
        sparks.clear()
        rings.clear()
        bannerText = "WAVE 1"
        bannerStartMs = SystemClock.uptimeMillis()
        engine.reset()
        onScoreChanged?.invoke(engine.score)
        invalidate()
    }

    fun getCurrentScore(): Int = engine.score

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val padX = dp(8f)
        val padY = dp(6f)
        val availW = (w - padX * 2f).coerceAtLeast(dp(180f))
        val availH = (h - padY * 2f).coerceAtLeast(dp(240f))

        val scaleX = availW / BrickBreakerEngine.ARENA_W
        val scaleY = availH / BrickBreakerEngine.ARENA_H
        scale = min(scaleX, scaleY)

        val drawnW = BrickBreakerEngine.ARENA_W * scale
        val drawnH = BrickBreakerEngine.ARENA_H * scale
        val left = (w - drawnW) * 0.5f
        val top = (h - drawnH) * 0.35f
        arenaRect.set(left, top, left + drawnW, top + drawnH)
    }

    private fun toPxX(lx: Float): Float = arenaRect.left + lx * scale
    private fun toPxY(ly: Float): Float = arenaRect.top + ly * scale
    private fun toPxLen(l: Float): Float = l * scale

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()
        val arenaRadius = dp(16f)

        // 1. Arena Container
        canvas.drawRoundRect(arenaRect, arenaRadius, arenaRadius, arenaBgPaint)
        canvas.drawRoundRect(arenaRect, arenaRadius, arenaRadius, arenaStrokePaint)

        // 2. Subtle Background Matrix Dots
        for (gx in 100 until 1000 step 100) {
            for (gy in 120 until 1320 step 120) {
                canvas.drawCircle(toPxX(gx.toFloat()), toPxY(gy.toFloat()), dp(1.2f), gridDotPaint)
            }
        }

        // 3. Top Minimal Arena HUD (Wave, Active Power-Ups, Life Pips)
        drawArenaHud(canvas)

        // 4. Shield Floor (if active)
        if (engine.shieldTimer > 0f) {
            val pulseAlpha = if (engine.shieldTimer < 2.5f && ((now / 150) % 2L == 0L)) 110 else 235
            shieldPaint.alpha = pulseAlpha
            val sy = toPxY(BrickBreakerEngine.SHIELD_Y)
            canvas.drawLine(arenaRect.left + dp(16f), sy, arenaRect.right - dp(16f), sy, shieldPaint)
        }

        // 5. Bricks
        val brickRadius = dp(5f)
        for (b in engine.bricks) {
            tmpRect.set(toPxX(b.left), toPxY(b.top), toPxX(b.right), toPxY(b.bottom))
            val color = brickColors[b.colorIndex % brickColors.size]
            brickPaint.color = color
            canvas.drawRoundRect(tmpRect, brickRadius, brickRadius, brickPaint)

            // Top sheen
            tmpRect2.set(tmpRect.left + dp(1.5f), tmpRect.top + dp(1.2f), tmpRect.right - dp(1.5f), tmpRect.top + tmpRect.height() * 0.28f)
            canvas.drawRoundRect(tmpRect2, dp(3f), dp(3f), brickSheenPaint)

            // Armor / Bomb detail
            if (b.kind == BrickBreakerEngine.BrickKind.BOMB) {
                brickStrokePaint.color = Color.WHITE
                canvas.drawCircle(tmpRect.centerX(), tmpRect.centerY(), dp(3.5f), brickSheenPaint)
                canvas.drawRoundRect(tmpRect, brickRadius, brickRadius, brickStrokePaint)
            } else if (b.hp > 1) {
                brickStrokePaint.color = Color.argb(170, 255, 255, 255)
                canvas.drawRoundRect(tmpRect, brickRadius, brickRadius, brickStrokePaint)
                // Small HP pips in center
                val pipR = dp(2f)
                val spacing = dp(6f)
                val startPipX = tmpRect.centerX() - ((b.hp - 1) * spacing) * 0.5f
                for (p in 0 until b.hp) {
                    canvas.drawCircle(startPipX + p * spacing, tmpRect.centerY(), pipR, ballPaint)
                }
            }
        }

        // 6. Power-Up Capsules
        for (pu in engine.powerUps) {
            val left = toPxX(pu.x - pu.width * 0.5f)
            val top = toPxY(pu.y - pu.height * 0.5f)
            val right = toPxX(pu.x + pu.width * 0.5f)
            val bottom = toPxY(pu.y + pu.height * 0.5f)
            tmpRect.set(left, top, right, bottom)
            val (bg, label) = when (pu.type) {
                BrickBreakerEngine.PowerUpType.WIDE -> Color.parseColor("#38BDF8") to "WIDE"
                BrickBreakerEngine.PowerUpType.MULTI -> Color.parseColor("#C084FC") to "×3"
                BrickBreakerEngine.PowerUpType.SHIELD -> Color.parseColor("#34D399") to "SHIELD"
            }
            powerUpPaint.color = bg
            canvas.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, powerUpPaint)
            canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + dp(3.5f), powerUpTextPaint)
        }

        // 7. Shock Rings (Bomb Detonations)
        for (ring in rings) {
            val t = ((now - ring.startMs).toFloat() / 340f).coerceIn(0f, 1f)
            ringPaint.color = Color.argb(((1f - t) * 220).toInt().coerceIn(0, 255), Color.red(ring.color), Color.green(ring.color), Color.blue(ring.color))
            canvas.drawCircle(toPxX(ring.x), toPxY(ring.y), dp(14f + t * 56f), ringPaint)
        }

        // 8. Sparks
        for (s in sparks) {
            val t = ((now - s.startMs).toFloat() / s.durationMs).coerceIn(0f, 1f)
            val alpha = ((1f - t) * 255).toInt().coerceIn(0, 255)
            brickPaint.color = Color.argb(alpha, Color.red(s.color), Color.green(s.color), Color.blue(s.color))
            val half = toPxLen(s.size) * (1f - t * 0.4f) * 0.5f
            val px = toPxX(s.x)
            val py = toPxY(s.y)
            tmpRect.set(px - half, py - half, px + half, py + half)
            canvas.drawRoundRect(tmpRect, dp(2f), dp(2f), brickPaint)
        }

        // 9. Paddle
        val pHalfW = engine.currentPaddleWidth * 0.5f
        val pHalfH = BrickBreakerEngine.PADDLE_H * 0.5f
        tmpRect.set(
            toPxX(engine.paddleX - pHalfW),
            toPxY(BrickBreakerEngine.PADDLE_Y - pHalfH),
            toPxX(engine.paddleX + pHalfW),
            toPxY(BrickBreakerEngine.PADDLE_Y + pHalfH)
        )
        canvas.drawRoundRect(tmpRect, tmpRect.height() * 0.5f, tmpRect.height() * 0.5f, paddlePaint)
        paddleCorePaint.color = if (engine.wideTimer > 0f) Color.parseColor("#38BDF8") else Color.parseColor("#0EA5E9")
        tmpRect2.set(
            tmpRect.centerX() - tmpRect.width() * 0.24f,
            tmpRect.top + dp(2f),
            tmpRect.centerX() + tmpRect.width() * 0.24f,
            tmpRect.bottom - dp(2f)
        )
        canvas.drawRoundRect(tmpRect2, tmpRect2.height() * 0.5f, tmpRect2.height() * 0.5f, paddleCorePaint)

        // 10. Ball Trails & Balls
        for (b in engine.balls) {
            val rPx = toPxLen(b.radius)
            for (i in b.trail.indices) {
                val (tx, ty) = b.trail[i]
                val fade = (1f - (i + 1).toFloat() / (b.trail.size + 1))
                trailPaint.color = Color.argb((fade * 90).toInt(), 56, 189, 248)
                canvas.drawCircle(toPxX(tx), toPxY(ty), rPx * fade * 0.85f, trailPaint)
            }
            canvas.drawCircle(toPxX(b.x), toPxY(b.y), rPx, ballPaint)
        }

        // 11. Subtle Pre-Launch Hint
        if (engine.isBallDocked && !engine.isGameOver) {
            titleTextPaint.color = Color.parseColor("#94A3B8")
            titleTextPaint.textSize = dp(12f)
            canvas.drawText("SLIDE TO AIM  •  TAP TO LAUNCH", arenaRect.centerX(), toPxY(BrickBreakerEngine.PADDLE_Y - 120f), titleTextPaint)
        }

        // 12. Wave Banner
        val banner = bannerText
        if (banner != null && !engine.isGameOver) {
            val elapsed = now - bannerStartMs
            val alpha = when {
                elapsed < 200L -> ((elapsed / 200f) * 255).toInt()
                elapsed > 1000L -> (((1300L - elapsed) / 300f) * 255).toInt()
                else -> 255
            }.coerceIn(0, 255)
            titleTextPaint.color = Color.argb(alpha, 56, 189, 248)
            titleTextPaint.textSize = dp(24f)
            canvas.drawText(banner, arenaRect.centerX(), arenaRect.centerY() + dp(40f), titleTextPaint)
        }

        // 13. Game Over Card
        if (engine.isGameOver) {
            drawGameOverOverlay(canvas)
        }
    }

    private fun drawArenaHud(canvas: Canvas) {
        val hudY = arenaRect.top + dp(24f)
        hudTextPaint.textAlign = Paint.Align.LEFT
        hudTextPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText("WAVE ${engine.wave}", arenaRect.left + dp(16f), hudY, hudTextPaint)

        // Active Buff Indicators in center
        val buffs = mutableListOf<Pair<String, Int>>()
        if (engine.wideTimer > 0f) buffs.add("WIDE ${engine.wideTimer.toInt() + 1}s" to Color.parseColor("#38BDF8"))
        if (engine.shieldTimer > 0f) buffs.add("SHIELD ${engine.shieldTimer.toInt() + 1}s" to Color.parseColor("#34D399"))
        if (buffs.isNotEmpty()) {
            hudTextPaint.textAlign = Paint.Align.CENTER
            hudTextPaint.color = buffs[0].second
            canvas.drawText(buffs.joinToString("  •  ") { it.first }, arenaRect.centerX(), hudY, hudTextPaint)
        }

        // Life Pips on right
        val pipRadius = dp(5f)
        val pipGap = dp(15f)
        val rightEdge = arenaRect.right - dp(18f)
        for (i in 0 until 3) {
            val cx = rightEdge - (2 - i) * pipGap
            val cy = hudY - dp(4f)
            brickPaint.color = if (i < engine.lives) Color.parseColor("#38BDF8") else Color.parseColor("#1E293B")
            canvas.drawCircle(cx, cy, pipRadius, brickPaint)
        }
    }

    private fun drawGameOverOverlay(canvas: Canvas) {
        canvas.drawRoundRect(arenaRect, dp(16f), dp(16f), overlayDimPaint)

        val cardW = arenaRect.width() * 0.80f
        val cardH = dp(192f)
        val cx = arenaRect.centerX()
        val cy = arenaRect.centerY()
        tmpRect.set(cx - cardW / 2f, cy - cardH / 2f, cx + cardW / 2f, cy + cardH / 2f)
        canvas.drawRoundRect(tmpRect, dp(18f), dp(18f), modalPaint)
        canvas.drawRoundRect(tmpRect, dp(18f), dp(18f), modalStrokePaint)

        titleTextPaint.color = Color.parseColor("#F8FAFC")
        titleTextPaint.textSize = dp(20f)
        canvas.drawText("Round Complete", cx, tmpRect.top + dp(44f), titleTextPaint)

        titleTextPaint.color = Color.parseColor("#94A3B8")
        titleTextPaint.textSize = dp(13f)
        canvas.drawText(
            "Score ${engine.score}  •  Wave ${engine.wave}",
            cx,
            tmpRect.top + dp(76f),
            titleTextPaint
        )

        val btnW = cardW * 0.68f
        restartBtnRect.set(cx - btnW / 2f, tmpRect.bottom - dp(66f), cx + btnW / 2f, tmpRect.bottom - dp(22f))
        paddleCorePaint.color = Color.parseColor("#0EA5E9")
        canvas.drawRoundRect(restartBtnRect, dp(12f), dp(12f), paddleCorePaint)

        titleTextPaint.color = Color.WHITE
        titleTextPaint.textSize = dp(14f)
        canvas.drawText("Play Again", restartBtnRect.centerX(), restartBtnRect.centerY() + dp(5f), titleTextPaint)
    }

    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchMoved = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (arenaRect.width() <= 0f) return super.onTouchEvent(event)

        val logicalX = ((event.x - arenaRect.left) / scale).coerceIn(0f, BrickBreakerEngine.ARENA_W)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = event.x
                touchDownY = event.y
                touchMoved = false
                if (engine.isGameOver) {
                    if (restartBtnRect.contains(event.x, event.y)) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        resetGame()
                    }
                    return true
                }
                engine.setPaddleCenter(logicalX)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!engine.isGameOver) {
                    if (kotlin.math.abs(event.x - touchDownX) > dp(10f) ||
                        kotlin.math.abs(event.y - touchDownY) > dp(10f)
                    ) {
                        touchMoved = true
                    }
                    engine.setPaddleCenter(logicalX)
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!engine.isGameOver && engine.isBallDocked && !touchMoved) {
                    if (engine.launchBall()) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        pause()
    }
}
