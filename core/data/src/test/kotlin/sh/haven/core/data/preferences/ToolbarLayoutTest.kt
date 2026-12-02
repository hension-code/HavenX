package sh.haven.core.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ToolbarLayoutTest {

    @Test
    fun `default layout supports aligned nav grid`() {
        assertTrue(ToolbarLayout.DEFAULT.supportsAlignedNavGrid())
    }

    @Test
    fun `placing slash before nav keys still supports aligned nav grid`() {
        val layout = ToolbarLayout(
            listOf(
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.KEYBOARD),
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH),
                    ToolbarItem.BuiltIn(ToolbarKey.ESC_KEY),
                    ToolbarItem.BuiltIn(ToolbarKey.HOME),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_UP),
                    ToolbarItem.BuiltIn(ToolbarKey.END),
                ),
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.CTRL),
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_LEFT),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_DOWN),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_RIGHT),
                ),
            ),
        )
        assertTrue(layout.supportsAlignedNavGrid())
    }

    @Test
    fun `interleaving non-nav key between nav keys disables aligned nav grid`() {
        val layout = ToolbarLayout(
            listOf(
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.HOME),
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_UP),
                ),
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_LEFT),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_DOWN),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_RIGHT),
                ),
            ),
        )
        assertFalse(layout.supportsAlignedNavGrid())
    }

    @Test
    fun `reordering nav keys or moving arrow keys to row 1 disables aligned nav grid`() {
        val reorderedArrows = ToolbarLayout(
            listOf(
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.ESC_KEY),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_LEFT),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_UP),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_DOWN),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_RIGHT),
                ),
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.CTRL),
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH),
                ),
            ),
        )
        assertFalse(reorderedArrows.supportsAlignedNavGrid())

        val reversedBottomNav = ToolbarLayout(
            listOf(
                listOf(ToolbarItem.BuiltIn(ToolbarKey.ESC_KEY)),
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_RIGHT),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_LEFT),
                ),
            ),
        )
        assertFalse(reversedBottomNav.supportsAlignedNavGrid())
    }

    @Test
    fun `single row, three rows, or rows without nav keys disable aligned nav grid`() {
        val singleRow = ToolbarLayout(
            listOf(listOf(ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH), ToolbarItem.BuiltIn(ToolbarKey.ARROW_UP))),
        )
        assertFalse(singleRow.supportsAlignedNavGrid())

        val threeRows = ToolbarLayout(
            listOf(
                listOf(ToolbarItem.BuiltIn(ToolbarKey.ARROW_UP)),
                listOf(ToolbarItem.BuiltIn(ToolbarKey.ARROW_DOWN)),
                listOf(ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH)),
            ),
        )
        assertFalse(threeRows.supportsAlignedNavGrid())

        val noNavKeys = ToolbarLayout(
            listOf(
                listOf(ToolbarItem.BuiltIn(ToolbarKey.ESC_KEY), ToolbarItem.BuiltIn(ToolbarKey.TAB_KEY)),
                listOf(ToolbarItem.BuiltIn(ToolbarKey.CTRL), ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH)),
            ),
        )
        assertFalse(noNavKeys.supportsAlignedNavGrid())
    }

    @Test
    fun `json round trip preserves custom key ordering`() {
        val original = ToolbarLayout(
            listOf(
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_SLASH),
                    ToolbarItem.BuiltIn(ToolbarKey.ESC_KEY),
                    ToolbarItem.Custom("cd", "cd "),
                ),
                listOf(
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_LEFT),
                    ToolbarItem.BuiltIn(ToolbarKey.SYM_PIPE),
                    ToolbarItem.BuiltIn(ToolbarKey.ARROW_RIGHT),
                ),
            ),
        )
        val decoded = ToolbarLayout.fromJson(original.toJson())
        assertEquals(original, decoded)
    }
}
