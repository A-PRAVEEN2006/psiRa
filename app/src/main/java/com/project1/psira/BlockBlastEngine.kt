package com.project1.psira

import kotlin.random.Random

/**
 * Pure Kotlin game engine for the 8x8 Block Blast puzzle.
 * Supports polyomino placement, simultaneous row/column clearing,
 * streak combos, perfect-clear bonuses, and fair tray generation.
 */
class BlockBlastEngine(private val random: Random = Random.Default) {

    companion object {
        const val GRID_SIZE = 8
        const val PALETTE_COUNT = 6

        private val TEMPLATES: List<Pair<Int, List<CellOffset>>> = listOf(
            // Tier 1: Small & versatile pieces
            1 to listOf(CellOffset(0, 0)),
            1 to listOf(CellOffset(0, 0), CellOffset(0, 1)),
            1 to listOf(CellOffset(0, 0), CellOffset(1, 0)),
            1 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2)),
            1 to listOf(CellOffset(0, 0), CellOffset(1, 0), CellOffset(2, 0)),
            1 to listOf(CellOffset(0, 0), CellOffset(1, 0), CellOffset(1, 1)),
            1 to listOf(CellOffset(0, 1), CellOffset(1, 0), CellOffset(1, 1)),

            // Tier 2: Medium strategic shapes
            2 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(1, 0), CellOffset(1, 1)),
            2 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2), CellOffset(0, 3)),
            2 to listOf(CellOffset(0, 0), CellOffset(1, 0), CellOffset(2, 0), CellOffset(3, 0)),
            2 to listOf(CellOffset(0, 0), CellOffset(1, 0), CellOffset(2, 0), CellOffset(2, 1)),
            2 to listOf(CellOffset(0, 1), CellOffset(1, 1), CellOffset(2, 1), CellOffset(2, 0)),
            2 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2), CellOffset(1, 1)),
            2 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(1, 1), CellOffset(1, 2)),
            2 to listOf(CellOffset(0, 1), CellOffset(0, 2), CellOffset(1, 0), CellOffset(1, 1)),

            // Tier 3: High-impact larger blocks
            3 to listOf(CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2), CellOffset(0, 3), CellOffset(0, 4)),
            3 to listOf(CellOffset(0, 0), CellOffset(1, 0), CellOffset(2, 0), CellOffset(3, 0), CellOffset(4, 0)),
            3 to listOf(
                CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2),
                CellOffset(1, 0), CellOffset(1, 1), CellOffset(1, 2)
            ),
            3 to listOf(
                CellOffset(0, 0), CellOffset(0, 1), CellOffset(0, 2),
                CellOffset(1, 0), CellOffset(1, 1), CellOffset(1, 2),
                CellOffset(2, 0), CellOffset(2, 1), CellOffset(2, 2)
            ),
            3 to listOf(
                CellOffset(0, 0), CellOffset(1, 0), CellOffset(2, 0),
                CellOffset(2, 1), CellOffset(2, 2)
            )
        )
    }

    data class CellOffset(val r: Int, val c: Int)

    data class BlockPiece(
        val id: Int,
        val cells: List<CellOffset>,
        val colorIndex: Int,
        val rows: Int,
        val cols: Int
    )

    data class ClearedCell(val r: Int, val c: Int, val colorIndex: Int)

    data class PlacementResult(
        val placed: Boolean,
        val clearedRows: List<Int> = emptyList(),
        val clearedCols: List<Int> = emptyList(),
        val clearedCells: List<ClearedCell> = emptyList(),
        val pointsEarned: Int = 0,
        val comboStreak: Int = 0,
        val isPerfectClear: Boolean = false,
        val isGameOver: Boolean = false
    )

    // 0 = empty, 1..PALETTE_COUNT = filled color index + 1
    val board: Array<IntArray> = Array(GRID_SIZE) { IntArray(GRID_SIZE) }
    val tray: Array<BlockPiece?> = arrayOfNulls(3)

    var score: Int = 0
        private set
    var comboStreak: Int = 0
        private set
    var maxCombo: Int = 0
        private set
    var totalLinesCleared: Int = 0
        private set
    var isGameOver: Boolean = false
        private set

    private var movesSinceClear: Int = 0
    private var nextPieceId: Int = 1

    init {
        reset()
    }

    fun reset() {
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                board[r][c] = 0
            }
        }
        score = 0
        comboStreak = 0
        maxCombo = 0
        totalLinesCleared = 0
        movesSinceClear = 0
        isGameOver = false
        refillTray()
    }

    fun getOccupiedCount(): Int {
        var count = 0
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                if (board[r][c] != 0) count++
            }
        }
        return count
    }

    fun isBoardEmpty(): Boolean = getOccupiedCount() == 0

    fun refillTray() {
        val occupancy = getOccupiedCount().toFloat() / (GRID_SIZE * GRID_SIZE)
        for (i in 0 until 3) {
            // Keep early-mid game exciting, and guarantee smaller recovery pieces when board gets dense
            val maxTier = when {
                i == 0 && occupancy > 0.55f -> 1
                occupancy > 0.72f -> 2
                else -> 3
            }
            tray[i] = createRandomPiece(maxTier)
        }
        if (!isAnyTrayMovePossible()) {
            // One fair pass to rescue a newly rolled tray if board has room for a small piece
            val smallFits = TEMPLATES.filter { it.first == 1 }.any { (_, cells) ->
                val p = buildPiece(cells, 0)
                canFitAnywhere(p)
            }
            if (smallFits) {
                val fittingSmalls = TEMPLATES.filter { it.first == 1 }.map { (_, cells) ->
                    buildPiece(cells, random.nextInt(PALETTE_COUNT))
                }.filter { canFitAnywhere(it) }
                if (fittingSmalls.isNotEmpty()) {
                    tray[0] = fittingSmalls[random.nextInt(fittingSmalls.size)]
                }
            }
        }
        isGameOver = !isAnyTrayMovePossible()
    }

    private fun createRandomPiece(maxTier: Int): BlockPiece {
        val pool = TEMPLATES.filter { it.first <= maxTier }
        val (_, cells) = pool[random.nextInt(pool.size)]
        return buildPiece(cells, random.nextInt(PALETTE_COUNT))
    }

    private fun buildPiece(cells: List<CellOffset>, colorIndex: Int): BlockPiece {
        val rows = (cells.maxOfOrNull { it.r } ?: 0) + 1
        val cols = (cells.maxOfOrNull { it.c } ?: 0) + 1
        return BlockPiece(
            id = nextPieceId++,
            cells = cells,
            colorIndex = colorIndex,
            rows = rows,
            cols = cols
        )
    }

    fun canPlace(piece: BlockPiece, startRow: Int, startCol: Int): Boolean {
        for (cell in piece.cells) {
            val r = startRow + cell.r
            val c = startCol + cell.c
            if (r !in 0 until GRID_SIZE || c !in 0 until GRID_SIZE) return false
            if (board[r][c] != 0) return false
        }
        return true
    }

    fun canFitAnywhere(piece: BlockPiece): Boolean {
        for (r in 0..(GRID_SIZE - piece.rows)) {
            for (c in 0..(GRID_SIZE - piece.cols)) {
                if (canPlace(piece, r, c)) return true
            }
        }
        return false
    }

    fun isAnyTrayMovePossible(): Boolean {
        for (piece in tray) {
            if (piece != null && canFitAnywhere(piece)) return true
        }
        return false
    }

    /**
     * Previews which rows and columns would become full if [piece] is placed at ([startRow], [startCol]).
     */
    fun previewClearedLines(piece: BlockPiece, startRow: Int, startCol: Int): Pair<List<Int>, List<Int>> {
        if (!canPlace(piece, startRow, startCol)) return emptyList<Int>() to emptyList()

        val tempOccupied = HashSet<Int>(piece.cells.size)
        for (cell in piece.cells) {
            tempOccupied.add((startRow + cell.r) * GRID_SIZE + (startCol + cell.c))
        }

        val fullRows = mutableListOf<Int>()
        for (r in 0 until GRID_SIZE) {
            var full = true
            for (c in 0 until GRID_SIZE) {
                if (board[r][c] == 0 && !tempOccupied.contains(r * GRID_SIZE + c)) {
                    full = false
                    break
                }
            }
            if (full) fullRows.add(r)
        }

        val fullCols = mutableListOf<Int>()
        for (c in 0 until GRID_SIZE) {
            var full = true
            for (r in 0 until GRID_SIZE) {
                if (board[r][c] == 0 && !tempOccupied.contains(r * GRID_SIZE + c)) {
                    full = false
                    break
                }
            }
            if (full) fullCols.add(c)
        }

        return fullRows to fullCols
    }

    fun placePiece(slotIndex: Int, startRow: Int, startCol: Int): PlacementResult {
        if (isGameOver || slotIndex !in 0..2) return PlacementResult(placed = false)
        val piece = tray[slotIndex] ?: return PlacementResult(placed = false)
        if (!canPlace(piece, startRow, startCol)) return PlacementResult(placed = false)

        val storedValue = piece.colorIndex + 1
        for (cell in piece.cells) {
            board[startRow + cell.r][startCol + cell.c] = storedValue
        }
        tray[slotIndex] = null

        val fullRows = mutableListOf<Int>()
        for (r in 0 until GRID_SIZE) {
            var full = true
            for (c in 0 until GRID_SIZE) {
                if (board[r][c] == 0) {
                    full = false
                    break
                }
            }
            if (full) fullRows.add(r)
        }

        val fullCols = mutableListOf<Int>()
        for (c in 0 until GRID_SIZE) {
            var full = true
            for (r in 0 until GRID_SIZE) {
                if (board[r][c] == 0) {
                    full = false
                    break
                }
            }
            if (full) fullCols.add(c)
        }

        val clearedCells = mutableListOf<ClearedCell>()
        val clearedCoords = HashSet<Int>()
        for (r in fullRows) {
            for (c in 0 until GRID_SIZE) {
                val key = r * GRID_SIZE + c
                if (clearedCoords.add(key) && board[r][c] != 0) {
                    clearedCells.add(ClearedCell(r, c, board[r][c] - 1))
                }
            }
        }
        for (c in fullCols) {
            for (r in 0 until GRID_SIZE) {
                val key = r * GRID_SIZE + c
                if (clearedCoords.add(key) && board[r][c] != 0) {
                    clearedCells.add(ClearedCell(r, c, board[r][c] - 1))
                }
            }
        }

        for (cell in clearedCells) {
            board[cell.r][cell.c] = 0
        }

        val linesCleared = fullRows.size + fullCols.size
        val placementPoints = piece.cells.size
        var clearPoints = 0
        var perfectClear = false

        if (linesCleared > 0) {
            comboStreak++
            movesSinceClear = 0
            totalLinesCleared += linesCleared
            if (comboStreak > maxCombo) maxCombo = comboStreak

            val basePerLine = when (linesCleared) {
                1 -> 10
                2 -> 25
                3 -> 45
                else -> 75
            }
            val streakBonus = (comboStreak - 1) * 10 * linesCleared
            perfectClear = isBoardEmpty()
            val perfectBonus = if (perfectClear) 300 else 0
            clearPoints = basePerLine * linesCleared + streakBonus + perfectBonus
        } else {
            movesSinceClear++
            if (movesSinceClear >= 3) {
                comboStreak = 0
            }
        }

        val earned = placementPoints + clearPoints
        score += earned

        if (tray.all { it == null }) {
            refillTray()
        } else {
            isGameOver = !isAnyTrayMovePossible()
        }

        return PlacementResult(
            placed = true,
            clearedRows = fullRows,
            clearedCols = fullCols,
            clearedCells = clearedCells,
            pointsEarned = earned,
            comboStreak = comboStreak,
            isPerfectClear = perfectClear,
            isGameOver = isGameOver
        )
    }
}
