/*
 * ConnectBot Terminal
 * Copyright 2025 Kenny Root
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.connectbot.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Interface for controlling text selection in the terminal.
 * This allows external components (UI chrome, keyboard handlers, accessibility) to control selection.
 */
interface SelectionController {
    /**
     * Check if selection mode is currently active.
     */
    val isSelectionActive: Boolean

    /**
     * Start selection mode at the current cursor position or center of screen.
     * @param mode The selection mode to use (BLOCK or LINE)
     */
    fun startSelection(mode: SelectionMode = SelectionMode.BLOCK)

    /**
     * Toggle selection mode on/off. If off, turns it on. If on, turns it off.
     */
    fun toggleSelection()

    /**
     * Move the selection cursor up by one row.
     */
    fun moveSelectionUp()

    /**
     * Move the selection cursor down by one row.
     */
    fun moveSelectionDown()

    /**
     * Move the selection cursor left by one column.
     */
    fun moveSelectionLeft()

    /**
     * Move the selection cursor right by one column.
     */
    fun moveSelectionRight()

    /**
     * Toggle between BLOCK and LINE selection modes.
     */
    fun toggleSelectionMode()

    /**
     * Finish the selection (stop extending it, but keep it active for copying).
     */
    fun finishSelection()

    /**
     * Copy the selected text to clipboard and clear the selection.
     * @return The selected text, or empty string if no selection
     */
    fun copySelection(): String

    /**
     * Read the currently selected text without modifying the clipboard or clearing the selection.
     */
    fun getSelectedText(): String = ""

    /**
     * Move the start selection anchor by the given row/column delta (clamped to valid bounds).
     */
    fun moveStartAnchor(dRow: Int, dCol: Int) {}

    /**
     * Move the end selection anchor by the given row/column delta (clamped to valid bounds).
     */
    fun moveEndAnchor(dRow: Int, dCol: Int) {}

    /**
     * Return structured data for the current selection (resolved across scrollback and screen).
     */
    fun getSelectionData(): SelectionData? = null

    /**
     * Clear the selection without copying.
     */
    fun clearSelection()
}

/**
 * Snapshot of a single selected terminal line resolved in buffer order.
 */
data class SelectedLineData(
    val fullText: String,
    val selectedText: String,
    val startCol: Int,
    val softWrapped: Boolean,
    val filledColumns: Int = 0
)

/**
 * Structured snapshot of the current selection, resolved across both scrollback and screen lines.
 */
data class SelectionData(
    val mode: SelectionMode,
    val columns: Int,
    val lines: List<SelectedLineData>
)

enum class SelectionMode {
    NONE,
    BLOCK,
    LINE
}

internal data class SelectionRange(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
) {
    fun contains(row: Int, col: Int): Boolean {
        val minRow = minOf(startRow, endRow)
        val maxRow = maxOf(startRow, endRow)

        if (row !in minRow..maxRow) return false

        if (startRow == endRow) {
            val minCol = minOf(startCol, endCol)
            val maxCol = maxOf(startCol, endCol)
            return col in minCol..maxCol
        }

        return when (row) {
            minRow -> col >= if (startRow < endRow) startCol else endCol
            maxRow -> col <= if (startRow < endRow) endCol else startCol
            else -> true
        }
    }

    fun getStartPosition(): Pair<Int, Int> {
        if (startRow == endRow) return Pair(startRow, minOf(startCol, endCol))
        if (startRow < endRow) return Pair(startRow, startCol)
        return Pair(endRow, endCol)
    }

    fun getEndPosition(): Pair<Int, Int> {
        if (startRow == endRow) return Pair(startRow, maxOf(startCol, endCol))
        if (startRow < endRow) return Pair(endRow, endCol)
        return Pair(startRow, startCol)
    }

    fun normalized(): SelectionRange {
        val (sRow, sCol) = getStartPosition()
        val (eRow, eCol) = getEndPosition()
        return SelectionRange(sRow, sCol, eRow, eCol)
    }
}

internal class SelectionManager {
    var mode by mutableStateOf(SelectionMode.NONE)
        private set

    var selectionRange by mutableStateOf<SelectionRange?>(null)
        private set

    var isSelecting by mutableStateOf(false)
        private set

    fun startSelection(row: Int, col: Int, mode: SelectionMode = SelectionMode.BLOCK) {
        this.mode = mode
        isSelecting = true
        selectionRange = SelectionRange(row, col, row, col)
    }

    /**
     * Expand the current single-cell selection to the contiguous non-whitespace
     * token (word/path/URL) on the given line. Called right after a long-press
     * starts selection so the two handles are immediately separated, making
     * drag-to-extend practical instead of both sitting on one cell.
     *
     * No-op if there is no selection, the line is null, or the anchor cell is
     * whitespace (e.g. the user long-pressed on a gap between words).
     */
    fun expandSelectionToWord(line: TerminalLine?) {
        val range = selectionRange ?: return
        if (line == null) return
        val cells = line.cells
        if (cells.isEmpty()) return
        val col = range.startCol.coerceIn(0, cells.lastIndex)
        if (isWordBoundary(cells[col].char)) return

        var startCol = col
        while (startCol > 0 && !isWordBoundary(cells[startCol - 1].char)) startCol--
        var endCol = col
        while (endCol < cells.lastIndex && !isWordBoundary(cells[endCol + 1].char)) endCol++

        if (startCol != col || endCol != col) {
            selectionRange = range.copy(startCol = startCol, endCol = endCol)
        }
    }

    private fun isWordBoundary(ch: Char): Boolean = ch == '\u0000' || ch.isWhitespace()

    fun updateSelection(row: Int, col: Int) {
        if (!isSelecting) return

        val range = selectionRange ?: return
        selectionRange = range.copy(endRow = row, endCol = col)
    }

    fun updateSelectionStart(row: Int, col: Int) {
        val range = selectionRange ?: return
        selectionRange = range.copy(startRow = row, startCol = col)
    }

    fun updateSelectionEnd(row: Int, col: Int) {
        val range = selectionRange ?: return
        selectionRange = range.copy(endRow = row, endCol = col)
    }

    fun updateSelectionRange(startRow: Int, startCol: Int, endRow: Int, endCol: Int) {
        if (selectionRange == null) return
        selectionRange = SelectionRange(startRow, startCol, endRow, endCol)
    }

    fun normalizeRange() {
        val range = selectionRange ?: return
        selectionRange = range.normalized()
    }

    fun moveStartAnchor(
        dRow: Int,
        dCol: Int,
        minRow: Int,
        maxRow: Int,
        maxCol: Int
    ) {
        val range = selectionRange?.normalized() ?: return
        val clampedMinRow = minOf(minRow, maxRow)
        val clampedMaxCol = maxCol.coerceAtLeast(0)
        var newRow = (range.startRow + dRow).coerceIn(clampedMinRow, maxRow)
        var newCol = range.startCol + dCol
        if (newCol < 0) {
            if (newRow > clampedMinRow) {
                newRow -= 1
                newCol = clampedMaxCol
            } else {
                newCol = 0
            }
        } else if (newCol > clampedMaxCol) {
            if (newRow < maxRow) {
                newRow += 1
                newCol = 0
            } else {
                newCol = clampedMaxCol
            }
        }
        selectionRange = range.copy(startRow = newRow, startCol = newCol)
    }

    fun moveEndAnchor(
        dRow: Int,
        dCol: Int,
        minRow: Int,
        maxRow: Int,
        maxCol: Int
    ) {
        val range = selectionRange?.normalized() ?: return
        val clampedMinRow = minOf(minRow, maxRow)
        val clampedMaxCol = maxCol.coerceAtLeast(0)
        var newRow = (range.endRow + dRow).coerceIn(clampedMinRow, maxRow)
        var newCol = range.endCol + dCol
        if (newCol < 0) {
            if (newRow > clampedMinRow) {
                newRow -= 1
                newCol = clampedMaxCol
            } else {
                newCol = 0
            }
        } else if (newCol > clampedMaxCol) {
            if (newRow < maxRow) {
                newRow += 1
                newCol = 0
            } else {
                newCol = clampedMaxCol
            }
        }
        selectionRange = range.copy(endRow = newRow, endCol = newCol)
    }

    fun moveSelectionUp(maxRow: Int) {
        val range = selectionRange ?: return
        if (isSelecting) {
            // During selection, move the end point up
            val newRow = (range.endRow - 1).coerceAtLeast(0)
            selectionRange = range.copy(endRow = newRow)
        } else {
            // After selection is finished, move both start and end up
            val newStartRow = (range.startRow - 1).coerceAtLeast(0)
            val newEndRow = (range.endRow - 1).coerceAtLeast(0)
            selectionRange = range.copy(startRow = newStartRow, endRow = newEndRow)
        }
    }

    fun moveSelectionDown(maxRow: Int) {
        val range = selectionRange ?: return
        if (isSelecting) {
            // During selection, move the end point down
            val newRow = (range.endRow + 1).coerceAtMost(maxRow - 1)
            selectionRange = range.copy(endRow = newRow)
        } else {
            // After selection is finished, move both start and end down
            val newStartRow = (range.startRow + 1).coerceAtMost(maxRow - 1)
            val newEndRow = (range.endRow + 1).coerceAtMost(maxRow - 1)
            selectionRange = range.copy(startRow = newStartRow, endRow = newEndRow)
        }
    }

    fun moveSelectionLeft(maxCol: Int) {
        val range = selectionRange ?: return
        if (isSelecting) {
            // During selection, move the end point left
            val newCol = (range.endCol - 1).coerceAtLeast(0)
            selectionRange = range.copy(endCol = newCol)
        } else {
            // After selection is finished, move both start and end left
            val newStartCol = (range.startCol - 1).coerceAtLeast(0)
            val newEndCol = (range.endCol - 1).coerceAtLeast(0)
            selectionRange = range.copy(startCol = newStartCol, endCol = newEndCol)
        }
    }

    fun moveSelectionRight(maxCol: Int) {
        val range = selectionRange ?: return
        if (isSelecting) {
            // During selection, move the end point right
            val newCol = (range.endCol + 1).coerceAtMost(maxCol - 1)
            selectionRange = range.copy(endCol = newCol)
        } else {
            // After selection is finished, move both start and end right
            val newStartCol = (range.startCol + 1).coerceAtMost(maxCol - 1)
            val newEndCol = (range.endCol + 1).coerceAtMost(maxCol - 1)
            selectionRange = range.copy(startCol = newStartCol, endCol = newEndCol)
        }
    }

    fun endSelection() {
        isSelecting = false
    }

    fun clearSelection() {
        mode = SelectionMode.NONE
        selectionRange = null
        isSelecting = false
    }

    fun toggleMode(cols: Int) {
        mode = when (mode) {
            SelectionMode.BLOCK -> SelectionMode.LINE
            SelectionMode.LINE -> SelectionMode.BLOCK
            SelectionMode.NONE -> SelectionMode.BLOCK
        }

        // Adjust selection range for line mode
        if (mode == SelectionMode.LINE && selectionRange != null) {
            val range = selectionRange!!
            selectionRange = range.copy(
                startCol = 0,
                endCol = cols - 1
            )
        }
    }

    private fun getBufferLine(
        snapshot: TerminalSnapshot,
        scrollbackPosition: Int,
        viewportRow: Int
    ): TerminalLine? {
        val bufferIndex = snapshot.scrollback.size - scrollbackPosition + viewportRow
        return when {
            bufferIndex < 0 -> null
            bufferIndex < snapshot.scrollback.size -> snapshot.scrollback[bufferIndex]
            else -> snapshot.lines.getOrNull(bufferIndex - snapshot.scrollback.size)
        }
    }

    private fun appendCellText(sb: StringBuilder, cell: TerminalLine.Cell) {
        sb.append(if (cell.char == '\u0000') ' ' else cell.char)
        cell.combiningChars.forEach { sb.append(it) }
    }

    fun getSelectionData(snapshot: TerminalSnapshot, scrollbackPosition: Int = 0): SelectionData? {
        val range = selectionRange ?: return null
        if (mode == SelectionMode.NONE) return null

        val (minRow, startRowCol) = range.getStartPosition()
        val (maxRow, endRowCol) = range.getEndPosition()

        val selectedLines = mutableListOf<SelectedLineData>()
        for (row in minRow..maxRow) {
            val line = getBufferLine(snapshot, scrollbackPosition, row) ?: continue
            if (line.cells.isEmpty()) {
                selectedLines.add(
                    SelectedLineData(
                        fullText = "",
                        selectedText = "",
                        startCol = 0,
                        softWrapped = line.softWrapped,
                        filledColumns = 0
                    )
                )
                continue
            }

            val sliceStartCol = when (mode) {
                SelectionMode.LINE -> 0
                SelectionMode.BLOCK -> if (row == minRow) startRowCol.coerceIn(0, line.cells.lastIndex) else 0
                SelectionMode.NONE -> 0
            }
            val sliceEndCol = when (mode) {
                SelectionMode.LINE -> line.cells.lastIndex
                SelectionMode.BLOCK -> if (row == maxRow) endRowCol.coerceIn(0, line.cells.lastIndex) else line.cells.lastIndex
                SelectionMode.NONE -> -1
            }

            val fullSb = StringBuilder(line.cells.size)
            val selectedSb = StringBuilder()
            var startCharOffset = 0
            var colCursor = 0
            var filledColumns = 0

            line.cells.forEachIndexed { col, cell ->
                if (col == sliceStartCol) {
                    startCharOffset = fullSb.length
                }
                appendCellText(fullSb, cell)
                if (col in sliceStartCol..sliceEndCol) {
                    appendCellText(selectedSb, cell)
                }
                val cellWidth = cell.width.coerceAtLeast(1)
                colCursor += cellWidth
                if ((cell.char != '\u0000' && cell.char != ' ') || cell.combiningChars.isNotEmpty()) {
                    filledColumns = colCursor
                }
            }

            val selectedText = if (line.softWrapped && row < maxRow) {
                selectedSb.toString()
            } else {
                selectedSb.toString().trimEnd()
            }

            selectedLines.add(
                SelectedLineData(
                    fullText = fullSb.toString(),
                    selectedText = selectedText,
                    startCol = startCharOffset,
                    softWrapped = line.softWrapped,
                    filledColumns = filledColumns
                )
            )
        }

        return SelectionData(
            mode = mode,
            columns = snapshot.cols,
            lines = selectedLines
        )
    }

    fun getSelectedText(snapshot: TerminalSnapshot, scrollbackPosition: Int = 0): String {
        val data = getSelectionData(snapshot, scrollbackPosition) ?: return ""
        return buildString {
            data.lines.forEachIndexed { index, line ->
                append(line.selectedText)
                // Only add newline for hard line breaks, not soft wraps.
                // This ensures that copying a long wrapped command doesn't
                // insert spurious newlines that break the command when pasted.
                if (index < data.lines.lastIndex && !line.softWrapped) {
                    append('\n')
                }
            }
        }.trimEnd()
    }

    fun isCellSelected(row: Int, col: Int): Boolean {
        val range = selectionRange ?: return false
        return when (mode) {
            SelectionMode.LINE -> {
                val minRow = minOf(range.startRow, range.endRow)
                val maxRow = maxOf(range.startRow, range.endRow)
                row in minRow..maxRow
            }
            SelectionMode.BLOCK -> range.contains(row, col)
            SelectionMode.NONE -> false
        }
    }
}
