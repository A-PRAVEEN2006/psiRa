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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Clean, responsive 8x8 Block Blast Canvas View.
 * Features elevated finger-offset dragging, live snap & line-clear ghost preview,
 * particle sparks, combo callouts, and an embedded game-over summary card.
 */
class BlockBlastView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val engine = BlockBlastEngine()

    var onScoreChanged: ((Int) -> Unit)? = null
    var onGameOver: ((finalScore: Int, maxCombo: Int) -> Unit)? = null

    private data class ClearingCellAnim(
        val r: Int,
        val c: Int,
        val color: Int,
        val startMs: Long
    )

    private data class Spark(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var size: Float,
        val color: Int,
        val startMs: Long,
        val durationMs: Long = 420L
    )

    private data class FloatingCallout(
        val title: String,
        val subtitle: String?,
        val x: Float,
        var y: Float,
        val color: Int,
        val startMs: Long
    )

    private val tileColors = intArrayOf(
        Color.parseColor("#38BDF8"), // Sky Cyan
        Color.parseColor("#818CF8"), // Indigo
        Color.parseColor("#34D399"), // Emerald
        Color.parseColor("#FBBF24"), // Amber
        Color.parseColor("#FB7185"), // Coral Rose
        Color.parseColor("#C084FC")  // Violet
    )

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    // Geometry
    private val boardRect = RectF()
    private val trayRect = RectF()
    private val slotRects = Array(3) { RectF() }
    private val restartBtnRect = RectF()
    private var cellStep = 0f
    private var cellDrawSize = 0f
    private var cellGap = 0f
    private var boardInnerLeft = 0f
    private var boardInnerTop = 0f
    private var statusTopY = 0f

    // Drag State
    private var draggingSlot = -1
    private var dragTouchX = 0f
    private var dragTouchY = 0f
    private var snapRow = -1
    private var snapCol = -1
    private var previewRows: List<Int> = emptyList()
    private var previewCols: List<Int> = emptyList()

    // Animations
    private val clearingCells = mutableListOf<ClearingCellAnim>()
    private val sparks = mutableListOf<Spark>()
    private val callouts = mutableListOf<FloatingCallout>()
    private var animScheduled = false
    private var lastFrameMs = 0L

    // Paints
    private val boardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F172A")
        style = Paint.Style.FILL
    }
    private val boardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E293B")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val socketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#162033")
        style = Paint.Style.FILL
    }
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(68, 255, 255, 255)
        style = Paint.Style.FILL
    }
    private val bevelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val linePreviewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val linePreviewStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
    }
    private val trayCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0C1322")
        style = Paint.Style.FILL
    }
    private val trayStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1B263B")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val statusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        textSize = dp(12f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val comboPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val comboPillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(11f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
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
    private val calloutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val tmpRect = RectF()
    private val tmpRect2 = RectF()

    private val animTick = Runnable {
        animScheduled = false
        val now = SystemClock.uptimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(8L, 48L)) / 1000f
        lastFrameMs = now

        clearingCells.removeAll { now - it.startMs >= 240L }
        val sparkIter = sparks.iterator()
        while (sparkIter.hasNext()) {
            val s = sparkIter.next()
            if (now - s.startMs >= s.durationMs) {
                sparkIter.remove()
            } else {
                s.x += s.vx * dt
                s.y += s.vy * dt
                s.vy += dp(460f) * dt
            }
        }
        val callIter = callouts.iterator()
        while (callIter.hasNext()) {
            val c = callIter.next()
            if (now - c.startMs >= 780L) {
                callIter.remove()
            } else {
                c.y -= dp(34f) * dt
            }
        }

        invalidate()
        if (clearingCells.isNotEmpty() || sparks.isNotEmpty() || callouts.isNotEmpty()) {
            scheduleAnim()
        }
    }

    private fun scheduleAnim() {
        if (!animScheduled) {
            animScheduled = true
            lastFrameMs = SystemClock.uptimeMillis()
            postOnAnimation(animTick)
        }
    }

    fun resetGame() {
        draggingSlot = -1
        snapRow = -1
        snapCol = -1
        previewRows = emptyList()
        previewCols = emptyList()
        clearingCells.clear()
        sparks.clear()
        callouts.clear()
        engine.reset()
        onScoreChanged?.invoke(engine.score)
        invalidate()
    }

    fun getCurrentScore(): Int = engine.score

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val sidePad = dp(8f)
        val statusHeight = dp(30f)
        val gapBetweenBoardAndTray = dp(14f)
        val bottomPad = dp(8f)

        val availW = w - sidePad * 2f
        val maxBoardByHeight = (h - statusHeight - gapBetweenBoardAndTray - bottomPad) * 0.69f
        val boardOuterSize = min(availW, maxBoardByHeight).coerceAtLeast(dp(180f))

        val boardLeft = (w - boardOuterSize) / 2f
        val boardTop = statusHeight + dp(6f)
        boardRect.set(boardLeft, boardTop, boardLeft + boardOuterSize, boardTop + boardOuterSize)
        statusTopY = dp(18f)

        val boardPad = dp(10f)
        cellGap = dp(4f)
        val innerSize = boardOuterSize - boardPad * 2f
        cellStep = (innerSize + cellGap) / BlockBlastEngine.GRID_SIZE
        cellDrawSize = cellStep - cellGap
        boardInnerLeft = boardRect.left + boardPad
        boardInnerTop = boardRect.top + boardPad

        val trayTop = boardRect.bottom + gapBetweenBoardAndTray
        val trayBottom = (h - bottomPad).coerceAtLeast(trayTop + dp(88f))
        val trayWidth = boardOuterSize
        val trayLeft = boardRect.left
        trayRect.set(trayLeft, trayTop, trayLeft + trayWidth, trayBottom)

        val slotW = trayWidth / 3f
        for (i in 0 until 3) {
            slotRects[i].set(
                trayLeft + i * slotW,
                trayTop,
                trayLeft + (i + 1) * slotW,
                trayBottom
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val now = SystemClock.uptimeMillis()

        // 1. Minimal Studio Status Row above board
        drawStatusBar(canvas)

        // 2. 8x8 Board Container
        val boardRadius = dp(16f)
        canvas.drawRoundRect(boardRect, boardRadius, boardRadius, boardBgPaint)
        canvas.drawRoundRect(boardRect, boardRadius, boardRadius, boardStrokePaint)

        // 3. Line-Clear Preview Highlights (rows & cols that will complete on drop)
        if (draggingSlot in 0..2 && snapRow >= 0 && snapCol >= 0) {
            val piece = engine.tray[draggingSlot]
            if (piece != null) {
                val pColor = tileColors[piece.colorIndex]
                linePreviewPaint.color = Color.argb(46, Color.red(pColor), Color.green(pColor), Color.blue(pColor))
                linePreviewStrokePaint.color = Color.argb(145, Color.red(pColor), Color.green(pColor), Color.blue(pColor))

                for (r in previewRows) {
                    val top = boardInnerTop + r * cellStep - dp(1f)
                    tmpRect.set(
                        boardInnerLeft - dp(1f),
                        top,
                        boardInnerLeft + BlockBlastEngine.GRID_SIZE * cellStep - cellGap + dp(1f),
                        top + cellDrawSize + dp(2f)
                    )
                    canvas.drawRoundRect(tmpRect, dp(6f), dp(6f), linePreviewPaint)
                    canvas.drawRoundRect(tmpRect, dp(6f), dp(6f), linePreviewStrokePaint)
                }
                for (c in previewCols) {
                    val left = boardInnerLeft + c * cellStep - dp(1f)
                    tmpRect.set(
                        left,
                        boardInnerTop - dp(1f),
                        left + cellDrawSize + dp(2f),
                        boardInnerTop + BlockBlastEngine.GRID_SIZE * cellStep - cellGap + dp(1f)
                    )
                    canvas.drawRoundRect(tmpRect, dp(6f), dp(6f), linePreviewPaint)
                    canvas.drawRoundRect(tmpRect, dp(6f), dp(6f), linePreviewStrokePaint)
                }
            }
        }

        // 4. Empty Cell Sockets & Placed Tiles
        val cellRadius = dp(6f)
        for (r in 0 until BlockBlastEngine.GRID_SIZE) {
            for (c in 0 until BlockBlastEngine.GRID_SIZE) {
                val left = boardInnerLeft + c * cellStep
                val top = boardInnerTop + r * cellStep
                tmpRect.set(left, top, left + cellDrawSize, top + cellDrawSize)
                canvas.drawRoundRect(tmpRect, cellRadius, cellRadius, socketPaint)

                val valAt = engine.board[r][c]
                if (valAt > 0) {
                    val color = tileColors[(valAt - 1) % tileColors.size]
                    drawStyledTile(canvas, tmpRect, color, 255, cellRadius)
                }
            }
        }

        // 5. Ghost Drop Preview on Board
        if (draggingSlot in 0..2 && snapRow >= 0 && snapCol >= 0) {
            val piece = engine.tray[draggingSlot]
            if (piece != null) {
                val color = tileColors[piece.colorIndex]
                for (cell in piece.cells) {
                    val r = snapRow + cell.r
                    val c = snapCol + cell.c
                    val left = boardInnerLeft + c * cellStep
                    val top = boardInnerTop + r * cellStep
                    tmpRect.set(left, top, left + cellDrawSize, top + cellDrawSize)
                    drawStyledTile(canvas, tmpRect, color, 108, cellRadius)
                }
            }
        }

        // 6. Line-Clear Shrink Pop Animation
        for (anim in clearingCells) {
            val t = ((now - anim.startMs).toFloat() / 240f).coerceIn(0f, 1f)
            val scale = 1f - t * 0.85f
            val alpha = ((1f - t) * 255).toInt().coerceIn(0, 255)
            val cx = boardInnerLeft + anim.c * cellStep + cellDrawSize / 2f
            val cy = boardInnerTop + anim.r * cellStep + cellDrawSize / 2f
            val half = (cellDrawSize * scale) / 2f
            tmpRect.set(cx - half, cy - half, cx + half, cy + half)
            drawStyledTile(canvas, tmpRect, anim.color, alpha, cellRadius * scale)
        }

        // 7. Bottom 3-Slot Piece Dock
        val trayRadius = dp(16f)
        canvas.drawRoundRect(trayRect, trayRadius, trayRadius, trayCardPaint)
        canvas.drawRoundRect(trayRect, trayRadius, trayRadius, trayStrokePaint)

        for (i in 0 until 3) {
            if (i == draggingSlot) continue
            val piece = engine.tray[i] ?: continue
            val slot = slotRects[i]
            val canFit = engine.canFitAnywhere(piece)
            val alpha = if (canFit) 255 else 95

            val maxDim = maxOf(piece.rows, piece.cols).coerceAtLeast(3)
            val previewCellStep = min(
                (slot.width() * 0.74f) / maxDim,
                (slot.height() * 0.72f) / maxDim
            ).coerceAtMost(cellStep * 0.64f)
            val previewDrawSize = previewCellStep * 0.88f

            val pieceW = (piece.cols - 1) * previewCellStep + previewDrawSize
            val pieceH = (piece.rows - 1) * previewCellStep + previewDrawSize
            val startX = slot.centerX() - pieceW / 2f
            val startY = slot.centerY() - pieceH / 2f
            val color = tileColors[piece.colorIndex]

            for (cell in piece.cells) {
                val x = startX + cell.c * previewCellStep
                val y = startY + cell.r * previewCellStep
                tmpRect.set(x, y, x + previewDrawSize, y + previewDrawSize)
                drawStyledTile(canvas, tmpRect, color, alpha, dp(4.5f))
            }
        }

        // 8. Actively Dragged Piece (1:1 Grid Scale, lifted above fingertip)
        if (draggingSlot in 0..2) {
            val piece = engine.tray[draggingSlot]
            if (piece != null) {
                val color = tileColors[piece.colorIndex]
                val (originX, originY) = getFloatingPieceOrigin(piece)
                for (cell in piece.cells) {
                    val x = originX + cell.c * cellStep
                    val y = originY + cell.r * cellStep
                    tmpRect.set(x, y, x + cellDrawSize, y + cellDrawSize)
                    drawStyledTile(canvas, tmpRect, color, 235, cellRadius)
                }
            }
        }

        // 9. Sparks
        for (s in sparks) {
            val t = ((now - s.startMs).toFloat() / s.durationMs).coerceIn(0f, 1f)
            val alpha = ((1f - t) * 255).toInt().coerceIn(0, 255)
            tilePaint.color = Color.argb(alpha, Color.red(s.color), Color.green(s.color), Color.blue(s.color))
            val half = s.size * (1f - t * 0.4f) / 2f
            tmpRect.set(s.x - half, s.y - half, s.x + half, s.y + half)
            canvas.drawRoundRect(tmpRect, dp(2f), dp(2f), tilePaint)
        }

        // 10. Floating Score / Combo Callouts
        for (c in callouts) {
            val t = ((now - c.startMs).toFloat() / 780f).coerceIn(0f, 1f)
            val alpha = ((1f - t * t) * 255).toInt().coerceIn(0, 255)
            calloutPaint.color = Color.argb(alpha, Color.red(c.color), Color.green(c.color), Color.blue(c.color))
            calloutPaint.textSize = dp(20f)
            canvas.drawText(c.title, c.x, c.y, calloutPaint)
            if (c.subtitle != null) {
                calloutPaint.color = Color.argb(alpha, 248, 250, 252)
                calloutPaint.textSize = dp(12f)
                canvas.drawText(c.subtitle, c.x, c.y + dp(17f), calloutPaint)
            }
        }

        // 11. Clean Game Over Overlay
        if (engine.isGameOver && clearingCells.isEmpty()) {
            drawGameOverOverlay(canvas)
        }
    }

    private fun drawStatusBar(canvas: Canvas) {
        val leftX = boardRect.left + dp(2f)
        if (engine.comboStreak > 1) {
            val label = "STREAK ×${engine.comboStreak}"
            val pillW = dp(92f)
            val pillH = dp(22f)
            tmpRect.set(leftX, statusTopY - dp(15f), leftX + pillW, statusTopY - dp(15f) + pillH)
            comboPillPaint.color = Color.parseColor("#0EA5E9")
            canvas.drawRoundRect(tmpRect, pillH / 2f, pillH / 2f, comboPillPaint)
            canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + dp(4f), comboPillTextPaint)
        } else {
            statusTextPaint.textAlign = Paint.Align.LEFT
            statusTextPaint.color = Color.parseColor("#64748B")
            canvas.drawText("8×8 GRID • DRAG BLOCKS TO CLEAR LINES", leftX, statusTopY, statusTextPaint)
        }

        statusTextPaint.textAlign = Paint.Align.RIGHT
        statusTextPaint.color = Color.parseColor("#94A3B8")
        canvas.drawText("LINES ${engine.totalLinesCleared}", boardRect.right - dp(2f), statusTopY, statusTextPaint)
        statusTextPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawStyledTile(canvas: Canvas, rect: RectF, color: Int, alpha: Int, radius: Float) {
        tilePaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawRoundRect(rect, radius, radius, tilePaint)

        if (alpha > 120 && rect.height() > dp(6f)) {
            // Subtle top glass sheen
            val sheenAlpha = (alpha * 0.24f).toInt().coerceIn(0, 80)
            highlightPaint.color = Color.argb(sheenAlpha, 255, 255, 255)
            tmpRect2.set(rect.left + dp(1.5f), rect.top + dp(1.2f), rect.right - dp(1.5f), rect.top + rect.height() * 0.26f)
            canvas.drawRoundRect(tmpRect2, radius * 0.6f, radius * 0.6f, highlightPaint)

            // Subtle bottom depth bevel
            val bevelAlpha = (alpha * 0.18f).toInt().coerceIn(0, 60)
            bevelPaint.color = Color.argb(bevelAlpha, 0, 0, 0)
            tmpRect2.set(rect.left + dp(1f), rect.bottom - rect.height() * 0.16f, rect.right - dp(1f), rect.bottom - dp(0.5f))
            canvas.drawRoundRect(tmpRect2, radius * 0.5f, radius * 0.5f, bevelPaint)
        }
    }

    private fun drawGameOverOverlay(canvas: Canvas) {
        canvas.drawRoundRect(boardRect, dp(16f), dp(16f), overlayDimPaint)

        val cardW = boardRect.width() * 0.80f
        val cardH = dp(196f)
        val cx = boardRect.centerX()
        val cy = boardRect.centerY()
        tmpRect.set(cx - cardW / 2f, cy - cardH / 2f, cx + cardW / 2f, cy + cardH / 2f)
        canvas.drawRoundRect(tmpRect, dp(18f), dp(18f), modalPaint)
        canvas.drawRoundRect(tmpRect, dp(18f), dp(18f), modalStrokePaint)

        calloutPaint.textAlign = Paint.Align.CENTER
        calloutPaint.color = Color.parseColor("#F8FAFC")
        calloutPaint.textSize = dp(20f)
        canvas.drawText("No Moves Left", cx, tmpRect.top + dp(44f), calloutPaint)

        calloutPaint.color = Color.parseColor("#94A3B8")
        calloutPaint.textSize = dp(13f)
        canvas.drawText(
            "Score ${engine.score}  •  Max Combo ×${maxOf(1, engine.maxCombo)}",
            cx,
            tmpRect.top + dp(74f),
            calloutPaint
        )
        canvas.drawText(
            "Lines Cleared: ${engine.totalLinesCleared}",
            cx,
            tmpRect.top + dp(96f),
            calloutPaint
        )

        val btnW = cardW * 0.68f
        val btnH = dp(44f)
        restartBtnRect.set(cx - btnW / 2f, tmpRect.bottom - dp(66f), cx + btnW / 2f, tmpRect.bottom - dp(22f))
        comboPillPaint.color = Color.parseColor("#0EA5E9")
        canvas.drawRoundRect(restartBtnRect, dp(12f), dp(12f), comboPillPaint)

        calloutPaint.color = Color.WHITE
        calloutPaint.textSize = dp(14f)
        canvas.drawText("Play Again", restartBtnRect.centerX(), restartBtnRect.centerY() + dp(5f), calloutPaint)
    }

    private fun getFloatingPieceOrigin(piece: BlockBlastEngine.BlockPiece): Pair<Float, Float> {
        val pieceW = (piece.cols - 1) * cellStep + cellDrawSize
        val pieceH = (piece.rows - 1) * cellStep + cellDrawSize
        val lift = cellStep * 2.15f
        val originX = dragTouchX - pieceW / 2f
        val originY = (dragTouchY - lift) - pieceH / 2f
        return originX to originY
    }

    private fun updateSnapPreview() {
        if (draggingSlot !in 0..2) {
            snapRow = -1
            snapCol = -1
            previewRows = emptyList()
            previewCols = emptyList()
            return
        }
        val piece = engine.tray[draggingSlot] ?: return
        val (originX, originY) = getFloatingPieceOrigin(piece)
        val candidateCol = ((originX - boardInnerLeft) / cellStep).roundToInt()
        val candidateRow = ((originY - boardInnerTop) / cellStep).roundToInt()

        val distOk = abs(originX - (boardInnerLeft + candidateCol * cellStep)) < cellStep * 0.72f &&
            abs(originY - (boardInnerTop + candidateRow * cellStep)) < cellStep * 0.72f

        if (distOk && engine.canPlace(piece, candidateRow, candidateCol)) {
            if (snapRow != candidateRow || snapCol != candidateCol) {
                snapRow = candidateRow
                snapCol = candidateCol
                val (rows, cols) = engine.previewClearedLines(piece, snapRow, snapCol)
                previewRows = rows
                previewCols = cols
            }
        } else {
            snapRow = -1
            snapCol = -1
            previewRows = emptyList()
            previewCols = emptyList()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (engine.isGameOver && clearingCells.isEmpty()) {
                    if (restartBtnRect.contains(event.x, event.y)) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        resetGame()
                    }
                    return true
                }

                // Check tray slot pickup
                for (i in 0 until 3) {
                    val slot = slotRects[i]
                    if (engine.tray[i] != null &&
                        event.x >= slot.left && event.x <= slot.right &&
                        event.y >= trayRect.top - dp(12f) && event.y <= trayRect.bottom + dp(12f)
                    ) {
                        draggingSlot = i
                        dragTouchX = event.x
                        dragTouchY = event.y
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        updateSnapPreview()
                        invalidate()
                        return true
                    }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (draggingSlot in 0..2) {
                    dragTouchX = event.x
                    dragTouchY = event.y
                    updateSnapPreview()
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (draggingSlot in 0..2) {
                    if (event.actionMasked == MotionEvent.ACTION_UP && snapRow >= 0 && snapCol >= 0) {
                        val slot = draggingSlot
                        val result = engine.placePiece(slot, snapRow, snapCol)
                        if (result.placed) {
                            onScoreChanged?.invoke(engine.score)
                            val linesCount = result.clearedRows.size + result.clearedCols.size
                            if (linesCount > 0) {
                                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                UiSoundManager.play(context, UiSoundManager.UiSound.GAME_CLEAR)
                                val now = SystemClock.uptimeMillis()
                                for (cell in result.clearedCells) {
                                    val color = tileColors[cell.colorIndex % tileColors.size]
                                    clearingCells.add(ClearingCellAnim(cell.r, cell.c, color, now))
                                    val cx = boardInnerLeft + cell.c * cellStep + cellDrawSize / 2f
                                    val cy = boardInnerTop + cell.r * cellStep + cellDrawSize / 2f
                                    repeat(3) {
                                        val angle = Random.nextFloat() * (Math.PI * 2.0).toFloat()
                                        val spd = dp(70f) + Random.nextFloat() * dp(130f)
                                        sparks.add(
                                            Spark(
                                                x = cx,
                                                y = cy,
                                                vx = cos(angle) * spd,
                                                vy = sin(angle) * spd - dp(60f),
                                                size = dp(4f) + Random.nextFloat() * dp(3f),
                                                color = color,
                                                startMs = now
                                            )
                                        )
                                    }
                                }
                                val title = when {
                                    result.isPerfectClear -> "PERFECT CLEAR!"
                                    linesCount >= 4 -> "QUAD +${result.pointsEarned}"
                                    linesCount == 3 -> "TRIPLE +${result.pointsEarned}"
                                    linesCount == 2 -> "DOUBLE +${result.pointsEarned}"
                                    else -> "+${result.pointsEarned}"
                                }
                                val subtitle = if (result.comboStreak > 1) "COMBO ×${result.comboStreak}" else null
                                val popX = (boardInnerLeft + snapCol * cellStep + cellDrawSize).coerceIn(
                                    boardRect.left + dp(70f),
                                    boardRect.right - dp(70f)
                                )
                                val popY = (boardInnerTop + snapRow * cellStep).coerceIn(
                                    boardRect.top + dp(40f),
                                    boardRect.bottom - dp(30f)
                                )
                                callouts.add(
                                    FloatingCallout(
                                        title = title,
                                        subtitle = subtitle,
                                        x = popX,
                                        y = popY,
                                        color = if (result.isPerfectClear) Color.parseColor("#34D399") else Color.parseColor("#38BDF8"),
                                        startMs = now
                                    )
                                )
                                scheduleAnim()
                            } else {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                UiSoundManager.play(context, UiSoundManager.UiSound.GAME_POP)
                            }
                            if (result.isGameOver) {
                                UiSoundManager.play(context, UiSoundManager.UiSound.GAME_OVER)
                                onGameOver?.invoke(engine.score, engine.maxCombo)
                            }
                        }
                    }
                    draggingSlot = -1
                    snapRow = -1
                    snapCol = -1
                    previewRows = emptyList()
                    previewCols = emptyList()
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(animTick)
        animScheduled = false
    }
}
