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

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SelectionManagerTest {
    private lateinit var selectionManager: SelectionManager

    @Before
    fun setup() {
        selectionManager = SelectionManager()
    }

    @Test
    fun testInitialState() {
        assertEquals(SelectionMode.NONE, selectionManager.mode)
        assertNull(selectionManager.selectionRange)
        assertFalse(selectionManager.isSelecting)
    }

    @Test
    fun testStartSelection() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)

        assertEquals(SelectionMode.BLOCK, selectionManager.mode)
        assertTrue(selectionManager.isSelecting)
        assertNotNull(selectionManager.selectionRange)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow)
        assertEquals(10, range.startCol)
        assertEquals(5, range.endRow)
        assertEquals(10, range.endCol)
    }

    @Test
    fun testMoveSelectionUpWhileSelecting() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionUp(20)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow) // Start unchanged
        assertEquals(10, range.startCol)
        assertEquals(4, range.endRow) // End moved up
        assertEquals(10, range.endCol)
    }

    @Test
    fun testMoveSelectionUpAtBoundary() {
        selectionManager.startSelection(0, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionUp(20)

        val range = selectionManager.selectionRange!!
        assertEquals(0, range.endRow) // Clamped at 0
    }

    @Test
    fun testMoveSelectionDownWhileSelecting() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionDown(20)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow) // Start unchanged
        assertEquals(10, range.startCol)
        assertEquals(6, range.endRow) // End moved down
        assertEquals(10, range.endCol)
    }

    @Test
    fun testMoveSelectionDownAtBoundary() {
        selectionManager.startSelection(19, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionDown(20)

        val range = selectionManager.selectionRange!!
        assertEquals(19, range.endRow) // Clamped at maxRow - 1
    }

    @Test
    fun testMoveSelectionLeftWhileSelecting() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionLeft(80)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow)
        assertEquals(10, range.startCol) // Start unchanged
        assertEquals(5, range.endRow)
        assertEquals(9, range.endCol) // End moved left
    }

    @Test
    fun testMoveSelectionLeftAtBoundary() {
        selectionManager.startSelection(5, 0, SelectionMode.BLOCK)

        selectionManager.moveSelectionLeft(80)

        val range = selectionManager.selectionRange!!
        assertEquals(0, range.endCol) // Clamped at 0
    }

    @Test
    fun testMoveSelectionRightWhileSelecting() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)

        selectionManager.moveSelectionRight(80)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow)
        assertEquals(10, range.startCol) // Start unchanged
        assertEquals(5, range.endRow)
        assertEquals(11, range.endCol) // End moved right
    }

    @Test
    fun testMoveSelectionRightAtBoundary() {
        selectionManager.startSelection(5, 79, SelectionMode.BLOCK)

        selectionManager.moveSelectionRight(80)

        val range = selectionManager.selectionRange!!
        assertEquals(79, range.endCol) // Clamped at maxCol - 1
    }

    @Test
    fun testMoveSelectionAfterFinished() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        assertFalse(selectionManager.isSelecting)

        // Move down after finishing - both start and end should move
        selectionManager.moveSelectionDown(20)

        val range = selectionManager.selectionRange!!
        assertEquals(6, range.startRow) // Both moved down
        assertEquals(6, range.endRow)
    }

    @Test
    fun testMoveSelectionUpAfterFinished() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.moveSelectionUp(20)

        val range = selectionManager.selectionRange!!
        assertEquals(4, range.startRow) // Both moved up
        assertEquals(4, range.endRow)
    }

    @Test
    fun testMoveSelectionLeftAfterFinished() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.moveSelectionLeft(80)

        val range = selectionManager.selectionRange!!
        assertEquals(9, range.startCol) // Both moved left
        assertEquals(9, range.endCol)
    }

    @Test
    fun testMoveSelectionRightAfterFinished() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.moveSelectionRight(80)

        val range = selectionManager.selectionRange!!
        assertEquals(11, range.startCol) // Both moved right
        assertEquals(11, range.endCol)
    }

    @Test
    fun testMultipleMovesWhileSelecting() {
        selectionManager.startSelection(10, 40, SelectionMode.BLOCK)

        // Move to create a rectangular selection
        selectionManager.moveSelectionDown(25)
        selectionManager.moveSelectionDown(25)
        selectionManager.moveSelectionRight(80)
        selectionManager.moveSelectionRight(80)
        selectionManager.moveSelectionRight(80)

        val range = selectionManager.selectionRange!!
        assertEquals(10, range.startRow)
        assertEquals(40, range.startCol)
        assertEquals(12, range.endRow) // Moved down 2
        assertEquals(43, range.endCol) // Moved right 3
    }

    @Test
    fun testClearSelectionResetsState() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.moveSelectionDown(20)
        selectionManager.moveSelectionRight(80)

        selectionManager.clearSelection()

        assertEquals(SelectionMode.NONE, selectionManager.mode)
        assertNull(selectionManager.selectionRange)
        assertFalse(selectionManager.isSelecting)
    }

    @Test
    fun testUpdateSelectionStart() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.updateSelectionStart(3, 8)

        val range = selectionManager.selectionRange!!
        assertEquals(3, range.startRow)
        assertEquals(8, range.startCol)
        assertEquals(5, range.endRow) // End unchanged
        assertEquals(10, range.endCol)
    }

    @Test
    fun testUpdateSelectionEnd() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.updateSelectionEnd(7, 12)

        val range = selectionManager.selectionRange!!
        assertEquals(5, range.startRow) // Start unchanged
        assertEquals(10, range.startCol)
        assertEquals(7, range.endRow)
        assertEquals(12, range.endCol)
    }

    @Test
    fun testToggleModeBlockToLine() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.endSelection()

        selectionManager.toggleMode(80)

        assertEquals(SelectionMode.LINE, selectionManager.mode)
        val range = selectionManager.selectionRange!!
        assertEquals(0, range.startCol) // Line mode uses full width
        assertEquals(79, range.endCol)
    }

    @Test
    fun testToggleModeLineToBlock() {
        selectionManager.startSelection(5, 10, SelectionMode.LINE)
        selectionManager.toggleMode(80)

        assertEquals(SelectionMode.BLOCK, selectionManager.mode)
    }

    @Test
    fun testIsCellSelectedInBlockMode() {
        selectionManager.startSelection(5, 10, SelectionMode.BLOCK)
        selectionManager.updateSelection(7, 15)
        selectionManager.endSelection()

        // Inside selection
        // Row 5: from col 10 onwards
        assertTrue(selectionManager.isCellSelected(5, 10))
        assertTrue(selectionManager.isCellSelected(5, 15))
        assertTrue(selectionManager.isCellSelected(5, 20))

        // Row 6: entire row (middle row)
        assertTrue(selectionManager.isCellSelected(6, 0))
        assertTrue(selectionManager.isCellSelected(6, 9))
        assertTrue(selectionManager.isCellSelected(6, 12))
        assertTrue(selectionManager.isCellSelected(6, 16))

        // Row 7: up to col 15
        assertTrue(selectionManager.isCellSelected(7, 0))
        assertTrue(selectionManager.isCellSelected(7, 10))
        assertTrue(selectionManager.isCellSelected(7, 15))

        // Outside selection
        assertFalse(selectionManager.isCellSelected(4, 10)) // Row before
        assertFalse(selectionManager.isCellSelected(8, 10)) // Row after
        assertFalse(selectionManager.isCellSelected(5, 9))  // Before startCol on first row
        assertFalse(selectionManager.isCellSelected(7, 16)) // After endCol on last row
    }

    @Test
    fun testIsCellSelectedInLineMode() {
        selectionManager.startSelection(5, 0, SelectionMode.LINE)
        selectionManager.updateSelection(7, 79)
        selectionManager.endSelection()

        // Entire rows 5, 6, 7 should be selected
        assertTrue(selectionManager.isCellSelected(5, 0))
        assertTrue(selectionManager.isCellSelected(5, 40))
        assertTrue(selectionManager.isCellSelected(6, 20))
        assertTrue(selectionManager.isCellSelected(7, 79))

        // Row 4 and 8 should not be selected
        assertFalse(selectionManager.isCellSelected(4, 0))
        assertFalse(selectionManager.isCellSelected(8, 0))
    }

    @Test
    fun testMoveWithoutStartingSelectionDoesNothing() {
        // Should not crash when moving without selection
        selectionManager.moveSelectionUp(20)
        selectionManager.moveSelectionDown(20)
        selectionManager.moveSelectionLeft(80)
        selectionManager.moveSelectionRight(80)

        assertNull(selectionManager.selectionRange)
    }

    @Test
    fun testComplexNavigationScenario() {
        // Start selection
        selectionManager.startSelection(10, 20, SelectionMode.BLOCK)
        assertTrue(selectionManager.isSelecting)

        // Extend selection by moving
        selectionManager.moveSelectionDown(25)
        selectionManager.moveSelectionDown(25)
        selectionManager.moveSelectionRight(80)
        selectionManager.moveSelectionRight(80)

        var range = selectionManager.selectionRange!!
        assertEquals(10, range.startRow)
        assertEquals(20, range.startCol)
        assertEquals(12, range.endRow)
        assertEquals(22, range.endCol)

        // Finish selection
        selectionManager.endSelection()
        assertFalse(selectionManager.isSelecting)

        // Now move the entire selection
        selectionManager.moveSelectionDown(25)
        selectionManager.moveSelectionRight(80)

        range = selectionManager.selectionRange!!
        assertEquals(11, range.startRow)
        assertEquals(21, range.startCol)
        assertEquals(13, range.endRow)
        assertEquals(23, range.endCol)

        // Clear it
        selectionManager.clearSelection()
        assertEquals(SelectionMode.NONE, selectionManager.mode)
    }

    @Test
    fun testMultiLineBlockCopyWhenStartColGreaterThanEndCol() {
        val snapshot = createSnapshotFromLines(
            screenTexts = listOf(
                "0123456789",
                "abcdefghij",
                "ABCDEFGHIJ"
            )
        )
        // Select from row 0 col 7 ("789") through row 2 col 2 ("ABC")
        selectionManager.startSelection(0, 7, SelectionMode.BLOCK)
        selectionManager.updateSelection(2, 2)
        selectionManager.endSelection()

        val text = selectionManager.getSelectedText(snapshot, scrollbackPosition = 0)
        assertEquals("789\nabcdefghij\nABC", text)
    }

    @Test
    fun testReversedMultiLineSelectionCopyAndNormalize() {
        val snapshot = createSnapshotFromLines(
            screenTexts = listOf(
                "hello world",
                "second line"
            )
        )
        // Reversed: start at bottom-left, end at top-right
        selectionManager.startSelection(1, 5, SelectionMode.BLOCK)
        selectionManager.updateSelection(0, 6)
        selectionManager.endSelection()

        assertEquals("world\nsecond", selectionManager.getSelectedText(snapshot))

        selectionManager.normalizeRange()
        val norm = selectionManager.selectionRange!!
        assertEquals(0, norm.startRow)
        assertEquals(6, norm.startCol)
        assertEquals(1, norm.endRow)
        assertEquals(5, norm.endCol)
    }

    @Test
    fun testPartialScrollbackAndMultiScreenSelection() {
        val snapshot = createSnapshotFromLines(
            scrollbackTexts = listOf("hist-0", "hist-1", "hist-2", "hist-3"),
            screenTexts = listOf("scr-0", "scr-1", "scr-2")
        )
        // Scrolled back 2 lines: viewport row 0=hist-2, 1=hist-3, 2=scr-0
        // Selection spans from viewport row -1 (hist-1, scrolled off top) to row 3 (scr-1, scrolled off bottom)
        selectionManager.startSelection(-1, 0, SelectionMode.BLOCK)
        selectionManager.updateSelection(3, 4)
        selectionManager.endSelection()

        val text = selectionManager.getSelectedText(snapshot, scrollbackPosition = 2)
        assertEquals("hist-1\nhist-2\nhist-3\nscr-0\nscr-1", text)
    }

    @Test
    fun testSoftWrapPreservesTrailingSpaceAndJoinsLines() {
        val snapshot = createSnapshotFromLines(
            screenTexts = listOf("echo hello ", "world"),
            softWrappedRows = setOf(0)
        )
        selectionManager.startSelection(0, 0, SelectionMode.BLOCK)
        selectionManager.updateSelection(1, 4)
        selectionManager.endSelection()

        assertEquals("echo hello world", selectionManager.getSelectedText(snapshot))
    }

    @Test
    fun testNullCellsSanitizedAndLeadingIndentPreserved() {
        val line = TerminalLine(
            row = 0,
            cells = listOf(' ', ' ', 'x', '\u0000', 'y', '\u0000', '\u0000').map { ch ->
                TerminalLine.Cell(char = ch, fgColor = Color.White, bgColor = Color.Black)
            }
        )
        val snapshot = TerminalSnapshot(
            lines = listOf(line),
            scrollback = emptyList(),
            cursorRow = 0,
            cursorCol = 0,
            cursorVisible = true,
            cursorBlink = false,
            cursorShape = CursorShape.BLOCK,
            terminalTitle = "",
            rows = 1,
            cols = 7,
            timestamp = 0L,
            sequenceNumber = 0L
        )
        selectionManager.startSelection(0, 0, SelectionMode.BLOCK)
        selectionManager.updateSelection(0, 6)
        selectionManager.endSelection()

        val text = selectionManager.getSelectedText(snapshot)
        assertEquals("  x y", text)
        assertFalse(text.contains('\u0000'))
    }

    @Test
    fun testMoveAnchorsClampAndWrapAcrossLines() {
        selectionManager.startSelection(0, 0, SelectionMode.BLOCK)
        selectionManager.updateSelection(1, 9)
        selectionManager.endSelection()

        // Clamped at top-left boundary
        selectionManager.moveStartAnchor(dRow = -1, dCol = -1, minRow = 0, maxRow = 5, maxCol = 9)
        assertEquals(0, selectionManager.selectionRange!!.startRow)
        assertEquals(0, selectionManager.selectionRange!!.startCol)

        // Wrap end anchor right from col 9 -> row 2 col 0
        selectionManager.moveEndAnchor(dRow = 0, dCol = 1, minRow = 0, maxRow = 5, maxCol = 9)
        assertEquals(2, selectionManager.selectionRange!!.endRow)
        assertEquals(0, selectionManager.selectionRange!!.endCol)

        // Wrap end anchor left from row 2 col 0 -> row 1 col 9
        selectionManager.moveEndAnchor(dRow = 0, dCol = -1, minRow = 0, maxRow = 5, maxCol = 9)
        assertEquals(1, selectionManager.selectionRange!!.endRow)
        assertEquals(9, selectionManager.selectionRange!!.endCol)
    }

    private fun createSnapshotFromLines(
        scrollbackTexts: List<String> = emptyList(),
        screenTexts: List<String>,
        cols: Int = maxOf(
            scrollbackTexts.maxOfOrNull { it.length } ?: 0,
            screenTexts.maxOfOrNull { it.length } ?: 1
        ),
        softWrappedRows: Set<Int> = emptySet()
    ): TerminalSnapshot {
        fun buildLine(row: Int, text: String, softWrapped: Boolean): TerminalLine {
            val cells = (0 until cols).map { i ->
                val ch = text.getOrNull(i) ?: '\u0000'
                TerminalLine.Cell(char = ch, fgColor = Color.White, bgColor = Color.Black)
            }
            return TerminalLine(row = row, cells = cells, softWrapped = softWrapped)
        }
        val sbLines = scrollbackTexts.mapIndexed { i, t -> buildLine(i, t, false) }
        val scrLines = screenTexts.mapIndexed { i, t -> buildLine(i, t, i in softWrappedRows) }
        return TerminalSnapshot(
            lines = scrLines,
            scrollback = sbLines,
            cursorRow = 0,
            cursorCol = 0,
            cursorVisible = true,
            cursorBlink = false,
            cursorShape = CursorShape.BLOCK,
            terminalTitle = "",
            rows = scrLines.size,
            cols = cols,
            timestamp = 0L,
            sequenceNumber = 0L
        )
    }
}
