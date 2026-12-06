package sh.haven.feature.terminal

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import org.connectbot.terminal.SelectedLineData
import org.connectbot.terminal.SelectionController
import org.connectbot.terminal.SelectionData
import org.connectbot.terminal.SelectionMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionToolbarTest {

    @Test
    fun `smartCopy unwraps soft-wrapped lines and keeps hard newlines`() {
        val data = SelectionData(
            mode = SelectionMode.BLOCK,
            columns = 10,
            lines = listOf(
                SelectedLineData(
                    fullText = "echo hello ",
                    selectedText = "echo hello ",
                    startCol = 0,
                    softWrapped = true,
                    filledColumns = 10,
                ),
                SelectedLineData(
                    fullText = "world     ",
                    selectedText = "world",
                    startCol = 0,
                    softWrapped = false,
                    filledColumns = 5,
                ),
                SelectedLineData(
                    fullText = "next line ",
                    selectedText = "next line",
                    startCol = 0,
                    softWrapped = false,
                    filledColumns = 9,
                ),
            ),
        )

        assertEquals("echo hello world\nnext line", smartCopy(data))
    }

    @Test
    fun `smartCopy strips consistent TUI vertical borders and extracts active panel`() {
        val data = SelectionData(
            mode = SelectionMode.BLOCK,
            columns = 24,
            lines = listOf(
                SelectedLineData(
                    fullText = "left 1 │ right panel 1",
                    selectedText = "right panel 1",
                    startCol = 9,
                    softWrapped = false,
                    filledColumns = 22,
                ),
                SelectedLineData(
                    fullText = "left 2 │ right panel 2",
                    selectedText = "left 2 │ right panel 2",
                    startCol = 0,
                    softWrapped = false,
                    filledColumns = 22,
                ),
            ),
        )

        assertEquals("right panel 1\nright panel 2", smartCopy(data))
    }

    @Test
    fun `SmartTerminalClipboard applies smartCopy via SelectionController without reflection`() {
        var writtenText: String? = null
        val delegate = object : ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                writtenText = annotatedString.text
            }

            override fun getText(): AnnotatedString? = writtenText?.let(::AnnotatedString)
        }
        val controller = object : SelectionController {
            override val isSelectionActive: Boolean = true
            override fun startSelection(mode: SelectionMode) {}
            override fun toggleSelection() {}
            override fun moveSelectionUp() {}
            override fun moveSelectionDown() {}
            override fun moveSelectionLeft() {}
            override fun moveSelectionRight() {}
            override fun toggleSelectionMode() {}
            override fun finishSelection() {}
            override fun copySelection(): String = ""
            override fun clearSelection() {}
            override fun getSelectionData(): SelectionData = SelectionData(
                mode = SelectionMode.BLOCK,
                columns = 10,
                lines = listOf(
                    SelectedLineData("0123456789", "0123456789", 0, softWrapped = false, filledColumns = 10),
                    SelectedLineData("abcdef    ", "abcdef", 0, softWrapped = false, filledColumns = 6),
                ),
            )
        }

        val smartClipboard = SmartTerminalClipboard(delegate = delegate, getController = { controller })
        smartClipboard.setText(AnnotatedString("raw fallback"))

        assertEquals("0123456789abcdef", writtenText)
    }
}
