package com.project1.psira

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameCloakEngineTest {

    @Test
    fun `BlockBlastEngine preview and line clear update score and combo`() {
        val engine = BlockBlastEngine(Random(42))
        // Pre-fill row 0 except column 0, and column 0 except row 0
        for (c in 1 until BlockBlastEngine.GRID_SIZE) {
            engine.board[0][c] = 1
        }
        for (r in 1 until BlockBlastEngine.GRID_SIZE) {
            engine.board[r][0] = 2
        }

        // Put a 1x1 piece in slot 0
        val single = BlockBlastEngine.BlockPiece(
            id = 999,
            cells = listOf(BlockBlastEngine.CellOffset(0, 0)),
            colorIndex = 0,
            rows = 1,
            cols = 1
        )
        engine.tray[0] = single

        val (prevRows, prevCols) = engine.previewClearedLines(single, 0, 0)
        assertEquals(listOf(0), prevRows)
        assertEquals(listOf(0), prevCols)
        assertEquals(0, engine.board[0][0]) // Preview must not mutate board

        val result = engine.placePiece(0, 0, 0)
        assertTrue(result.placed)
        assertEquals(listOf(0), result.clearedRows)
        assertEquals(listOf(0), result.clearedCols)
        assertEquals(1, result.comboStreak)
        assertTrue(result.isPerfectClear)
        assertTrue(engine.isBoardEmpty())
        assertTrue(result.pointsEarned > 300)
    }

    @Test
    fun `BlockBlastEngine detects game over when no tray piece fits`() {
        val engine = BlockBlastEngine(Random(7))
        // Fill entire board except (0,0)
        for (r in 0 until BlockBlastEngine.GRID_SIZE) {
            for (c in 0 until BlockBlastEngine.GRID_SIZE) {
                engine.board[r][c] = 1
            }
        }
        engine.board[0][0] = 0

        // Put a 2x2 piece in slot 0 and leave slots 1..2 empty, plus put a 1x1 in slot 1 to test placing slot 1
        engine.tray[0] = BlockBlastEngine.BlockPiece(
            id = 1001,
            cells = listOf(
                BlockBlastEngine.CellOffset(0, 0),
                BlockBlastEngine.CellOffset(0, 1),
                BlockBlastEngine.CellOffset(1, 0),
                BlockBlastEngine.CellOffset(1, 1)
            ),
            colorIndex = 1,
            rows = 2,
            cols = 2
        )
        engine.tray[1] = BlockBlastEngine.BlockPiece(
            id = 1002,
            cells = listOf(BlockBlastEngine.CellOffset(0, 0)),
            colorIndex = 2,
            rows = 1,
            cols = 1
        )
        engine.tray[2] = null

        // Placing 1x1 at (0,0) clears row 0 and col 0, so let's make row 0 and col 0 have an empty neighborless blocker?
        // Instead verify canFitAnywhere directly on the 2x2 piece
        assertFalse(engine.canFitAnywhere(engine.tray[0]!!))
        assertTrue(engine.isAnyTrayMovePossible())

        // Now remove slot 1 and ensure game over is detected after failed/empty check
        engine.tray[1] = null
        assertFalse(engine.isAnyTrayMovePossible())
    }

    @Test
    fun `BrickBreakerEngine paddle clamping, launch, brick hit, and life loss work`() {
        val engine = BrickBreakerEngine(Random(123))
        assertTrue(engine.isBallDocked)
        assertEquals(3, engine.lives)
        assertTrue(engine.bricks.isNotEmpty())

        // Clamping test
        engine.setPaddleCenter(-500f)
        assertTrue(engine.paddleX > 0f)
        engine.setPaddleCenter(5000f)
        assertTrue(engine.paddleX < BrickBreakerEngine.ARENA_W)

        // Launch ball
        assertTrue(engine.launchBall())
        assertFalse(engine.isBallDocked)
        assertTrue(engine.balls[0].vy < 0f)

        // Position ball just below first brick moving straight up
        val targetBrick = engine.bricks.last()
        val initialBrickHp = targetBrick.hp
        engine.balls[0].x = targetBrick.centerX
        engine.balls[0].y = targetBrick.bottom + engine.balls[0].radius - 1f
        engine.balls[0].vx = 0f
        engine.balls[0].vy = -600f

        val events = engine.step(0.016f)
        assertTrue(events.impacts.isNotEmpty())
        assertTrue(targetBrick.hp < initialBrickHp || !engine.bricks.contains(targetBrick))
        if (initialBrickHp == 1) {
            assertTrue(engine.score > 0)
        }

        // Force ball below arena to test life loss
        engine.balls.clear()
        engine.balls.add(
            BrickBreakerEngine.Ball(
                x = 500f,
                y = BrickBreakerEngine.ARENA_H + 50f,
                vx = 0f,
                vy = 500f
            )
        )
        val lifeEvent = engine.step(0.016f)
        assertTrue(lifeEvent.lifeLost)
        assertEquals(2, engine.lives)
        assertTrue(engine.isBallDocked)
        assertFalse(engine.isGameOver)
    }

    @Test
    fun `BrickBreakerEngine wave advances when all bricks are cleared`() {
        val engine = BrickBreakerEngine(Random(99))
        engine.bricks.clear()
        // Add a single 1-HP normal brick right above ball
        val singleBrick = BrickBreakerEngine.Brick(
            id = 500,
            left = 440f,
            top = 300f,
            right = 560f,
            bottom = 340f,
            hp = 1,
            maxHp = 1,
            colorIndex = 0,
            kind = BrickBreakerEngine.BrickKind.NORMAL
        )
        engine.bricks.add(singleBrick)
        engine.launchBall()
        engine.balls[0].x = 500f
        engine.balls[0].y = 345f
        engine.balls[0].vx = 0f
        engine.balls[0].vy = -600f

        val events = engine.step(0.02f)
        assertEquals(1, events.waveCleared)
        assertEquals(2, engine.wave)
        assertTrue(engine.bricks.isNotEmpty())
        assertTrue(engine.isBallDocked)
    }
}
