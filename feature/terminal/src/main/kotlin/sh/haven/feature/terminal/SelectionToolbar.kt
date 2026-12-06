package sh.haven.feature.terminal

import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.connectbot.terminal.SelectionController
import org.connectbot.terminal.SelectionData

/** True if the character is a vertical box-drawing border. */
private fun isVerticalBorder(ch: Char): Boolean {
    return ch == '│' || ch == '┃' || ch == '║' || ch == '|' ||
        ch == '┆' || ch == '┇' || ch == '┊' || ch == '┋'
}

/**
 * Find column positions where vertical border characters appear consistently
 * across selected lines, indicating TUI panel boundaries.
 */
private fun findConsistentBorderColumns(lines: List<String>): Set<Int> {
    if (lines.size < 2) return emptySet()

    val nonEmptyLines = lines.count { it.isNotBlank() }
    if (nonEmptyLines < 2) return emptySet()

    val maxLen = lines.maxOf { it.length }
    val borderCounts = IntArray(maxLen)

    for (line in lines) {
        for ((col, ch) in line.withIndex()) {
            if (isVerticalBorder(ch)) {
                borderCounts[col]++
            }
        }
    }

    // A column is a consistent border if it has a vertical border in >=60% of non-empty lines
    val threshold = (nonEmptyLines * 0.6).toInt().coerceAtLeast(2)
    return borderCounts.indices.filter { borderCounts[it] >= threshold }.toSet()
}

/**
 * Extract text from the panel that contains [startCol], bounded by
 * consistent vertical border columns.
 */
private fun extractPanelContent(
    lines: List<String>,
    borderCols: Set<Int>,
    startCol: Int,
): String {
    val sortedBorders = borderCols.sorted()
    val leftBorder = sortedBorders.lastOrNull { it < startCol } ?: -1
    val rightBorder = sortedBorders.firstOrNull { it > startCol }
        ?: (lines.maxOfOrNull { it.length } ?: 0)

    return lines.map { line ->
        val start = (leftBorder + 1).coerceAtLeast(0)
        val end = rightBorder.coerceAtMost(line.length)
        if (start < end) line.substring(start, end).trim() else ""
    }.joinToString("\n").trimEnd()
}

/**
 * Join selected lines while unwrapping soft-wrapped lines (either explicitly
 * marked by the emulator or filling the full terminal column width).
 */
internal fun extractWithSoftWrapUnwrap(data: SelectionData): String {
    val result = StringBuilder()
    data.lines.forEachIndexed { index, line ->
        result.append(line.selectedText)
        if (index < data.lines.lastIndex) {
            val isSoftWrap = line.softWrapped ||
                (data.columns > 0 && line.filledColumns >= data.columns)
            if (!isSoftWrap) {
                result.append('\n')
            }
        }
    }
    return result.toString().trimEnd()
}

/**
 * Smart copy: extracts text from the terminal selection with two enhancements:
 * 1. TUI border stripping — detects vertical box-drawing borders and extracts
 *    only the panel content where the selection started.
 * 2. Soft-wrap unwrapping — joins lines that were soft-wrapped at the terminal
 *    width boundary, so copied text reads as it would in a wider terminal.
 *
 * Uses [SelectionController.getSelectionData], which natively resolves both
 * scrollback history and multi-screen ranges without reflection.
 */
internal fun smartCopy(controller: SelectionController): String? {
    val data = controller.getSelectionData() ?: return null
    return smartCopy(data)
}

internal fun smartCopy(data: SelectionData): String? {
    if (data.lines.isEmpty()) return null
    val fullTexts = data.lines.map { it.fullText }
    val borderCols = findConsistentBorderColumns(fullTexts)

    return if (borderCols.isNotEmpty()) {
        extractPanelContent(fullTexts, borderCols, data.lines.first().startCol)
    } else {
        extractWithSoftWrapUnwrap(data)
    }
}

/**
 * ClipboardManager wrapper that applies smart copy processing (border stripping,
 * soft-wrap unwrapping) to all text written from the terminal. Used via
 * CompositionLocalProvider to intercept all terminal copy actions.
 */
class SmartTerminalClipboard(
    private val delegate: androidx.compose.ui.platform.ClipboardManager,
    private val getController: () -> SelectionController?,
) : androidx.compose.ui.platform.ClipboardManager by delegate {

    override fun setText(annotatedString: AnnotatedString) {
        val controller = getController()
        if (controller != null) {
            val processed = smartCopy(controller)
            if (processed != null) {
                delegate.setText(AnnotatedString(processed))
                return
            }
        }
        delegate.setText(annotatedString)
    }
}

/** Which selection anchor the d-pad arrows control. */
private enum class AnchorTarget { START, END }

@Composable
fun SelectionToolbar(
    controller: SelectionController,
    hyperlinkUri: String? = null,
    bracketPasteMode: Boolean = false,
    onPaste: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Surface(
        tonalElevation = 2.dp,
        modifier = modifier,
    ) {
        SelectionToolbarContent(
            controller = controller,
            hyperlinkUri = hyperlinkUri,
            bracketPasteMode = bracketPasteMode,
            onPaste = onPaste,
        )
    }
}

/**
 * Selection toolbar row content without a Surface wrapper.
 * Used by [KeyboardToolbar] to embed selection controls in place of a keyboard
 * row, keeping total toolbar height constant.
 */
@Composable
fun SelectionToolbarContent(
    controller: SelectionController,
    hyperlinkUri: String? = null,
    bracketPasteMode: Boolean = false,
    onPaste: (String) -> Unit = {},
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var anchorTarget by remember { mutableStateOf(AnchorTarget.END) }

    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val copiedMsg = stringResource(R.string.copied)
        SelectionIconButton(Icons.Filled.ContentCopy, stringResource(R.string.copy)) {
            val text = controller.copySelection()
            if (text.isNotEmpty()) {
                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
            }
        }

        // Paste (wrapped in bracket paste sequences when mode 2004 is active)
        SelectionIconButton(Icons.Filled.ContentPaste, stringResource(R.string.paste)) {
            val text = clipboardManager.getText()?.text
            if (!text.isNullOrEmpty()) {
                controller.clearSelection()
                if (bracketPasteMode) {
                    onPaste("\u001b[200~$text\u001b[201~")
                } else {
                    onPaste(text)
                }
            }
        }

        // Open URL (detected in selection text, or from OSC 8 hyperlink)
        // Reads selection without overwriting clipboard or clearing selection on miss.
        val noUrlMsg = stringResource(R.string.no_url_detected)
        SelectionIconButton(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open)) {
            val raw = controller.getSelectedText().trim()
            val joined = raw.replace(Regex("\\s*\\n\\s*"), "")
            val url = detectUrl(raw) ?: detectUrl(joined) ?: hyperlinkUri
            if (url != null) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
                    if (url.contains("://")) url else "https://$url"
                )))
                controller.clearSelection()
            } else {
                Toast.makeText(context, noUrlMsg, Toast.LENGTH_SHORT).show()
            }
        }

        // Anchor target toggle: Start / End
        SelectionToggleButton(
            label = if (anchorTarget == AnchorTarget.START) {
                stringResource(R.string.start)
            } else {
                stringResource(R.string.end)
            },
            active = anchorTarget == AnchorTarget.START,
            onClick = {
                anchorTarget = if (anchorTarget == AnchorTarget.END)
                    AnchorTarget.START else AnchorTarget.END
            },
        )

        // D-pad arrows
        SelectionIconButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.up)) {
            moveAnchor(controller, anchorTarget, dCol = 0, dRow = -1)
        }
        SelectionIconButton(Icons.Filled.KeyboardArrowDown, stringResource(R.string.down)) {
            moveAnchor(controller, anchorTarget, dCol = 0, dRow = 1)
        }
        SelectionIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.left)) {
            moveAnchor(controller, anchorTarget, dCol = -1, dRow = 0)
        }
        SelectionIconButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.right)) {
            moveAnchor(controller, anchorTarget, dCol = 1, dRow = 0)
        }

        // Dismiss selection
        SelectionIconButton(Icons.Filled.Close, stringResource(R.string.cancel)) {
            controller.clearSelection()
        }
    }
}

private fun moveAnchor(
    controller: SelectionController,
    target: AnchorTarget,
    dCol: Int,
    dRow: Int,
) {
    if (target == AnchorTarget.START) {
        controller.moveStartAnchor(dRow = dRow, dCol = dCol)
    } else {
        controller.moveEndAnchor(dRow = dRow, dCol = dCol)
    }
}

@Composable
private fun SelectionToggleButton(label: String, active: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(7.dp),
        modifier = Modifier
            .padding(horizontal = 1.dp)
            .height(32.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        colors = if (active) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
    ) {
        Text(label, fontSize = 11.sp, lineHeight = 11.sp)
    }
}

@Composable
private fun SelectionIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}

/**
 * Detect a URL in the selected text. Returns null if no URL found.
 * Auto-adds "https://" if the matched text has no scheme.
 */
internal fun detectUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val matcher = Patterns.WEB_URL.matcher(text)
    if (!matcher.find()) return null
    val url = matcher.group()
    return if (url.contains("://")) url else "https://$url"
}
