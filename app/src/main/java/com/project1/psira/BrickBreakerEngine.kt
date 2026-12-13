package com.project1.psira

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure Kotlin game engine for Brick Breaker Pro.
 * Operates in a clean 1000 x 1380 logical arena with sub-stepped physics,
 * multi-hit & bomb bricks, power-up capsules, wave progressions, and skill paddle aiming.
 */
class BrickBreakerEngine(private val random: Random = Random.Default) {

    companion object {
        const val ARENA_W = 1000f
        const val ARENA_H = 1380f
        const val PADDLE_Y = ARENA_H - 115f
        const val PADDLE_H = 26f
        const val BASE_PADDLE_W = 220f
        const val WIDE_PADDLE_W = 330f
        const val SHIELD_Y = ARENA_H - 38f
        const val MAX_BALLS = 6
    }

    enum class BrickKind { NORMAL, ARMORED, BOMB }
    enum class PowerUpType { WIDE, MULTI, SHIELD }

    data class Brick(
        val id: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        var hp: Int,
        val maxHp: Int,
        val colorIndex: Int,
        val kind: BrickKind
    ) {
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    data class Ball(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        val radius: Float = 14f,
        val trail: MutableList<Pair<Float, Float>> = mutableListOf()
    )

    data class PowerUp(
        var x: Float,
        var y: Float,
        val type: PowerUpType,
        val width: Float = 72f,
        val height: Float = 30f,
        val vy: Float = 240f
    )

    data class BrickImpactEvent(
        val x: Float,
        val y: Float,
        val colorIndex: Int,
        val destroyed: Boolean,
        val wasBomb: Boolean
    )

    data class StepEvents(
        val impacts: List<BrickImpactEvent> = emptyList(),
        val collectedPowerUps: List<PowerUpType> = emptyList(),
        val waveCleared: Int? = null,
        val lifeLost: Boolean = false,
        val gameOver: Boolean = false
    )

    val bricks = mutableListOf<Brick>()
    val balls = mutableListOf<Ball>()
    val powerUps = mutableListOf<PowerUp>()

    var paddleX: Float = ARENA_W * 0.5f
        private set
    var score: Int = 0
        private set
    var lives: Int = 3
        private set
    var wave: Int = 1
        private set
    var hitCombo: Int = 0
        private set
    var isBallDocked: Boolean = true
        private set
    var isGameOver: Boolean = false
        private set
    var wideTimer: Float = 0f
        private set
    var shieldTimer: Float = 0f
        private set

    private var nextBrickId = 1

    init {
        reset()
    }

    val currentPaddleWidth: Float
        get() = if (wideTimer > 0f) WIDE_PADDLE_W else BASE_PADDLE_W

    fun reset() {
        score = 0
        lives = 3
        wave = 1
        hitCombo = 0
        wideTimer = 0f
        shieldTimer = 0f
        isGameOver = false
        paddleX = ARENA_W * 0.5f
        powerUps.clear()
        buildWave(wave)
        dockSingleBall()
    }

    fun setPaddleCenter(targetX: Float) {
        val halfW = currentPaddleWidth * 0.5f + 12f
        paddleX = targetX.coerceIn(halfW, ARENA_W - halfW)
        if (isBallDocked && balls.isNotEmpty()) {
            balls[0].x = paddleX
            balls[0].y = PADDLE_Y - PADDLE_H * 0.5f - balls[0].radius - 2f
        }
    }

    fun launchBall(): Boolean {
        if (isGameOver || !isBallDocked || balls.isEmpty()) return false
        isBallDocked = false
        val speed = getBallSpeed()
        val bias = ((paddleX - ARENA_W * 0.5f) / (ARENA_W * 0.5f)).coerceIn(-0.4f, 0.4f)
        val angleDeg = (bias * 28f).let { if (abs(it) < 10f) if (random.nextBoolean()) 16f else -16f else it }
        val rad = angleDeg * (PI.toFloat() / 180f)
        val b = balls[0]
        b.vx = sin(rad) * speed
        b.vy = -cos(rad) * speed
        return true
    }

    private fun getBallSpeed(): Float = (740f + (wave - 1) * 42f).coerceAtMost(1060f)

    private fun dockSingleBall() {
        balls.clear()
        val r = 14f
        balls.add(Ball(x = paddleX, y = PADDLE_Y - PADDLE_H * 0.5f - r - 2f, vx = 0f, vy = 0f, radius = r))
        isBallDocked = true
    }

    fun buildWave(waveNum: Int) {
        bricks.clear()
        val cols = 8
        val rows = 7
        val marginX = 44f
        val topY = 128f
        val gapX = 10f
        val gapY = 10f
        val brickW = (ARENA_W - marginX * 2f - gapX * (cols - 1)) / cols
        val brickH = 42f
        val pattern = (waveNum - 1) % 5
        val cycleBonus = (waveNum - 1) / 5

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val include = when (pattern) {
                    0 -> r < 6 // Classic Arch
                    1 -> abs(r - 3) + abs((c - 3.5f)).toInt() <= 4 // Diamond Matrix
                    2 -> c != 3 && c != 4 || r == 1 || r == 4 // Twin Citadel
                    3 -> (r + c) % 2 == 0 || r <= 1 // Checker Barrage
                    else -> r == 0 || r == 5 || c == 0 || c == cols - 1 || (r in 2..3 && c in 2..5) // Fortress
                }
                if (!include) continue

                val isBomb = when (pattern) {
                    0 -> r == 3 && (c == 3 || c == 4)
                    1 -> r == 3 && (c == 3 || c == 4)
                    2 -> r == 2 && (c == 1 || c == 6)
                    3 -> r == 3 && (c == 2 || c == 5)
                    else -> r == 2 && (c == 3 || c == 4)
                }

                val baseHp = when {
                    isBomb -> 1
                    r == 0 -> 3
                    r <= 2 -> 2
                    else -> 1
                }
                val hp = (baseHp + cycleBonus).coerceAtMost(4)
                val kind = when {
                    isBomb -> BrickKind.BOMB
                    hp >= 2 -> BrickKind.ARMORED
                    else -> BrickKind.NORMAL
                }
                val colorIndex = when {
                    isBomb -> 4 // Coral/Orange accent
                    hp >= 3 -> 5 // Violet
                    hp == 2 -> 3 // Amber
                    else -> (r + c) % 3 // Cyan / Indigo / Emerald
                }

                val left = marginX + c * (brickW + gapX)
                val top = topY + r * (brickH + gapY)
                bricks.add(
                    Brick(
                        id = nextBrickId++,
                        left = left,
                        top = top,
                        right = left + brickW,
                        bottom = top + brickH,
                        hp = hp,
                        maxHp = hp,
                        colorIndex = colorIndex,
                        kind = kind
                    )
                )
            }
        }
    }

    fun step(dtSec: Float): StepEvents {
        if (isGameOver) return StepEvents()
        val dt = dtSec.coerceIn(0f, 0.04f)

        if (wideTimer > 0f) {
            wideTimer = (wideTimer - dt).coerceAtLeast(0f)
            setPaddleCenter(paddleX) // Keep paddle inside arena if shrinking back
        }
        if (shieldTimer > 0f) {
            shieldTimer = (shieldTimer - dt).coerceAtLeast(0f)
        }

        val impacts = mutableListOf<BrickImpactEvent>()
        val collected = mutableListOf<PowerUpType>()

        // Move active powerups & check paddle catch
        val pHalfW = currentPaddleWidth * 0.5f
        val pTop = PADDLE_Y - PADDLE_H * 0.5f
        val pBottom = PADDLE_Y + PADDLE_H * 0.5f
        val puIter = powerUps.iterator()
        while (puIter.hasNext()) {
            val pu = puIter.next()
            pu.y += pu.vy * dt
            val caught = pu.x + pu.width * 0.5f >= paddleX - pHalfW &&
                pu.x - pu.width * 0.5f <= paddleX + pHalfW &&
                pu.y + pu.height * 0.5f >= pTop &&
                pu.y - pu.height * 0.5f <= pBottom
            if (caught) {
                applyPowerUp(pu.type)
                collected.add(pu.type)
                score += 25
                puIter.remove()
            } else if (pu.y - pu.height * 0.5f > ARENA_H + 20f) {
                puIter.remove()
            }
        }

        if (isBallDocked) {
            return StepEvents(collectedPowerUps = collected)
        }

        // Sub-step each ball so fast velocities never skip bricks
        val speedTarget = getBallSpeed()
        val deadBalls = mutableListOf<Ball>()

        for (ball in balls) {
            ball.trail.add(0, ball.x to ball.y)
            if (ball.trail.size > 8) ball.trail.removeAt(ball.trail.lastIndex)

            val totalMove = hypot(ball.vx * dt, ball.vy * dt)
            val subSteps = ((totalMove / 8f).toInt() + 1).coerceIn(1, 10)
            val subDt = dt / subSteps

            for (s in 0 until subSteps) {
                ball.x += ball.vx * subDt
                ball.y += ball.vy * subDt

                // Left / Right / Top walls
                if (ball.x - ball.radius < 0f) {
                    ball.x = ball.radius
                    ball.vx = abs(ball.vx)
                } else if (ball.x + ball.radius > ARENA_W) {
                    ball.x = ARENA_W - ball.radius
                    ball.vx = -abs(ball.vx)
                }
                if (ball.y - ball.radius < 0f) {
                    ball.y = ball.radius
                    ball.vy = abs(ball.vy)
                }

                // Shield barrier bounce
                if (shieldTimer > 0f && ball.vy > 0f &&
                    ball.y + ball.radius >= SHIELD_Y - 6f &&
                    ball.y - ball.radius <= SHIELD_Y + 10f
                ) {
                    ball.y = SHIELD_Y - 6f - ball.radius
                    ball.vy = -abs(ball.vy)
                }

                // Paddle bounce with skill angle reflection
                if (ball.vy > 0f &&
                    ball.x + ball.radius >= paddleX - pHalfW &&
                    ball.x - ball.radius <= paddleX + pHalfW &&
                    ball.y + ball.radius >= pTop &&
                    ball.y - ball.radius <= pBottom
                ) {
                    ball.y = pTop - ball.radius
                    val hitRatio = ((ball.x - paddleX) / pHalfW).coerceIn(-0.95f, 0.95f)
                    val angle = hitRatio * (62f * PI.toFloat() / 180f)
                    val curSpeed = hypot(ball.vx, ball.vy).coerceIn(speedTarget * 0.95f, speedTarget * 1.15f)
                    ball.vx = sin(angle) * curSpeed
                    ball.vy = -cos(angle) * curSpeed
                    hitCombo = 0
                }

                // Brick collision (one brick per substep for deterministic reflection)
                val hitBrick = findCollidingBrick(ball)
                if (hitBrick != null) {
                    resolveBrickReflection(ball, hitBrick)
                    enforceVerticalMin(ball)
                    damageBrick(hitBrick, impacts)
                }
            }

            if (ball.y - ball.radius > ARENA_H + 24f) {
                deadBalls.add(ball)
            }
        }

        if (deadBalls.isNotEmpty()) {
            balls.removeAll(deadBalls)
        }

        var lifeLost = false
        if (balls.isEmpty()) {
            lives--
            lifeLost = true
            hitCombo = 0
            wideTimer = 0f
            shieldTimer = 0f
            powerUps.clear()
            if (lives <= 0) {
                isGameOver = true
                return StepEvents(
                    impacts = impacts,
                    collectedPowerUps = collected,
                    lifeLost = true,
                    gameOver = true
                )
            } else {
                dockSingleBall()
            }
        }

        var waveCleared: Int? = null
        if (bricks.isEmpty()) {
            val clearedWave = wave
            score += 120 * wave
            wave++
            waveCleared = clearedWave
            powerUps.clear()
            buildWave(wave)
            dockSingleBall()
        }

        return StepEvents(
            impacts = impacts,
            collectedPowerUps = collected,
            waveCleared = waveCleared,
            lifeLost = lifeLost,
            gameOver = isGameOver
        )
    }

    private fun findCollidingBrick(ball: Ball): Brick? {
        for (brick in bricks) {
            val closestX = ball.x.coerceIn(brick.left, brick.right)
            val closestY = ball.y.coerceIn(brick.top, brick.bottom)
            val dx = ball.x - closestX
            val dy = ball.y - closestY
            if (dx * dx + dy * dy <= ball.radius * ball.radius) {
                return brick
            }
        }
        return null
    }

    private fun resolveBrickReflection(ball: Ball, brick: Brick) {
        val overlapLeft = (ball.x + ball.radius) - brick.left
        val overlapRight = brick.right - (ball.x - ball.radius)
        val overlapTop = (ball.y + ball.radius) - brick.top
        val overlapBottom = brick.bottom - (ball.y - ball.radius)

        val minX = minOf(overlapLeft, overlapRight)
        val minY = minOf(overlapTop, overlapBottom)

        if (minX < minY) {
            ball.vx = -ball.vx
            if (overlapLeft < overlapRight) ball.x = brick.left - ball.radius else ball.x = brick.right + ball.radius
        } else {
            ball.vy = -ball.vy
            if (overlapTop < overlapBottom) ball.y = brick.top - ball.radius else ball.y = brick.bottom + ball.radius
        }
    }

    private fun enforceVerticalMin(ball: Ball) {
        val spd = hypot(ball.vx, ball.vy)
        if (spd <= 0.001f) return
        val minVy = spd * 0.25f
        if (abs(ball.vy) < minVy) {
            val signY = if (ball.vy >= 0f) 1f else -1f
            val signX = if (ball.vx >= 0f) 1f else -1f
            ball.vy = signY * minVy
            ball.vx = signX * kotlin.math.sqrt((spd * spd - minVy * minVy).coerceAtLeast(1f))
        }
    }

    private fun damageBrick(brick: Brick, impacts: MutableList<BrickImpactEvent>) {
        brick.hp -= 1
        val destroyed = brick.hp <= 0
        impacts.add(
            BrickImpactEvent(
                x = brick.centerX,
                y = brick.centerY,
                colorIndex = brick.colorIndex,
                destroyed = destroyed,
                wasBomb = destroyed && brick.kind == BrickKind.BOMB
            )
        )
        if (destroyed) {
            bricks.remove(brick)
            hitCombo++
            val comboBonus = (hitCombo - 1).coerceAtMost(6) * 5
            score += brick.maxHp * 15 + comboBonus

            if (brick.kind == BrickKind.BOMB) {
                triggerBombSplash(brick, impacts)
            } else {
                maybeSpawnPowerUp(brick)
            }
        }
    }

    private fun triggerBombSplash(source: Brick, impacts: MutableList<BrickImpactEvent>) {
        val radiusX = source.width * 1.45f
        val radiusY = source.height * 1.65f
        val affected = bricks.filter {
            abs(it.centerX - source.centerX) <= radiusX && abs(it.centerY - source.centerY) <= radiusY
        }.toList()

        for (target in affected) {
            if (!bricks.contains(target)) continue
            target.hp -= 2
            val destroyed = target.hp <= 0
            impacts.add(
                BrickImpactEvent(
                    x = target.centerX,
                    y = target.centerY,
                    colorIndex = target.colorIndex,
                    destroyed = destroyed,
                    wasBomb = destroyed && target.kind == BrickKind.BOMB
                )
            )
            if (destroyed) {
                bricks.remove(target)
                score += target.maxHp * 15
                if (target.kind == BrickKind.BOMB) {
                    triggerBombSplash(target, impacts)
                }
            }
        }
    }

    private fun maybeSpawnPowerUp(brick: Brick) {
        if (powerUps.size >= 3) return
        val chance = if (brick.kind == BrickKind.ARMORED) 0.30f else 0.18f
        if (random.nextFloat() < chance) {
            val type = PowerUpType.entries[random.nextInt(PowerUpType.entries.size)]
            powerUps.add(PowerUp(x = brick.centerX, y = brick.centerY, type = type))
        }
    }

    private fun applyPowerUp(type: PowerUpType) {
        when (type) {
            PowerUpType.WIDE -> {
                wideTimer = 11f
                setPaddleCenter(paddleX)
            }
            PowerUpType.SHIELD -> {
                shieldTimer = 11f
            }
            PowerUpType.MULTI -> {
                val source = balls.firstOrNull() ?: return
                if (isBallDocked) {
                    launchBall()
                }
                val baseSpeed = getBallSpeed()
                val angles = floatArrayOf(-26f, 26f)
                for (deg in angles) {
                    if (balls.size >= MAX_BALLS) break
                    val rad = deg * (PI.toFloat() / 180f)
                    val curVx = source.vx
                    val curVy = source.vy
                    val nx = curVx * cos(rad) - curVy * sin(rad)
                    val ny = curVx * sin(rad) + curVy * cos(rad)
                    val len = hypot(nx, ny).coerceAtLeast(1f)
                    val cloned = Ball(
                        x = source.x,
                        y = source.y,
                        vx = (nx / len) * baseSpeed,
                        vy = (ny / len) * baseSpeed,
                        radius = source.radius
                    )
                    enforceVerticalMin(cloned)
                    balls.add(cloned)
                }
            }
        }
    }
}
