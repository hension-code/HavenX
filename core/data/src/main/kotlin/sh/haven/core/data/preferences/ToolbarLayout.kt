package sh.haven.core.data.preferences

import org.json.JSONArray
import org.json.JSONObject

/**
 * A single item on the keyboard toolbar.
 *
 * [BuiltIn] references a [ToolbarKey] by ID — it gets special rendering
 * (icons for arrows, toggle state for modifiers, keyboard show/hide, etc.).
 *
 * [Custom] is a user-defined key with a display label and a string to send.
 * The [send] string is converted to UTF-8 bytes. Escape sequences use
 * standard JSON unicode escapes, e.g. `\u001b[A` for arrow-up.
 */
sealed class ToolbarItem {
    data class BuiltIn(val key: ToolbarKey) : ToolbarItem()
    data class Custom(val label: String, val send: String) : ToolbarItem()

    val displayLabel: String get() = when (this) {
        is BuiltIn -> key.label
        is Custom -> label
    }
}

/**
 * Complete toolbar layout: an ordered list of rows, each containing ordered items.
 *
 * JSON format:
 * ```json
 * [
 *   ["keyboard", "esc", "tab", "shift", "ctrl", "alt"],
 *   ["arrow_left", {"label": "|", "send": "|"}, {"label": "PgUp", "send": "\u001b[5~"}]
 * ]
 * ```
 *
 * - String elements reference built-in keys by ID (see [ToolbarKey.id]).
 * - Object elements define custom keys: `{"label": "...", "send": "..."}`.
 */
data class ToolbarLayout(val rows: List<List<ToolbarItem>>) {

    val row1: List<ToolbarItem> get() = rows.getOrElse(0) { emptyList() }
    val row2: List<ToolbarItem> get() = rows.getOrElse(1) { emptyList() }

    /**
     * Whether this layout is compatible with the fixed 2x4 aligned navigation block grid.
     *
     * Returns true only when:
     * - There are exactly 2 rows and at least one navigation key is present
     * - In row 1, any navigation keys form a contiguous block (no non-nav keys interleaved)
     *   using only top-row nav keys in canonical order (`Home, ↑, End, PgUp`)
     * - In row 2, any navigation keys form a contiguous block (no non-nav keys interleaved)
     *   using only bottom-row nav keys in canonical order (`←, ↓, →, PgDn`)
     *
     * When false (e.g. user reordered nav keys, placed symbols between nav keys, or moved nav
     * keys across rows), renderers should draw each row strictly in its configured item order.
     */
    fun supportsAlignedNavGrid(): Boolean {
        if (rows.size != 2) return false
        val row1Navs = extractContiguousNavBlock(row1) ?: return false
        val row2Navs = extractContiguousNavBlock(row2) ?: return false
        if (row1Navs.isEmpty() && row2Navs.isEmpty()) return false
        return isOrderedSubsequence(row1Navs, ALIGNED_NAV_TOP) &&
            isOrderedSubsequence(row2Navs, ALIGNED_NAV_BOTTOM)
    }

    fun toJson(): String {
        val arr = JSONArray()
        for (row in rows) {
            val rowArr = JSONArray()
            for (item in row) {
                when (item) {
                    is ToolbarItem.BuiltIn -> rowArr.put(item.key.id)
                    is ToolbarItem.Custom -> rowArr.put(JSONObject().apply {
                        put("label", item.label)
                        put("send", item.send)
                    })
                }
            }
            arr.put(rowArr)
        }
        return arr.toString(2)
    }

    companion object {
        private val ALIGNED_NAV_TOP = listOf(
            ToolbarKey.HOME,
            ToolbarKey.ARROW_UP,
            ToolbarKey.END,
            ToolbarKey.PGUP,
        )
        private val ALIGNED_NAV_BOTTOM = listOf(
            ToolbarKey.ARROW_LEFT,
            ToolbarKey.ARROW_DOWN,
            ToolbarKey.ARROW_RIGHT,
            ToolbarKey.PGDN,
        )
        private val ALL_NAV_KEYS = (ALIGNED_NAV_TOP + ALIGNED_NAV_BOTTOM).toSet()

        /**
         * Returns the nav keys in [row] if they appear as a single contiguous slice with no
         * duplicates; returns null if any non-nav key sits between two nav keys or a nav key repeats.
         */
        private fun extractContiguousNavBlock(row: List<ToolbarItem>): List<ToolbarKey>? {
            val firstIdx = row.indexOfFirst { it is ToolbarItem.BuiltIn && it.key in ALL_NAV_KEYS }
            if (firstIdx == -1) return emptyList()
            val lastIdx = row.indexOfLast { it is ToolbarItem.BuiltIn && it.key in ALL_NAV_KEYS }
            val result = ArrayList<ToolbarKey>(lastIdx - firstIdx + 1)
            val seen = HashSet<ToolbarKey>()
            for (i in firstIdx..lastIdx) {
                val item = row[i] as? ToolbarItem.BuiltIn ?: return null
                if (item.key !in ALL_NAV_KEYS) return null
                if (!seen.add(item.key)) return null
                result.add(item.key)
            }
            return result
        }

        private fun isOrderedSubsequence(candidate: List<ToolbarKey>, canonical: List<ToolbarKey>): Boolean {
            var pos = -1
            for (key in candidate) {
                val idx = canonical.indexOf(key)
                if (idx <= pos) return false
                pos = idx
            }
            return true
        }

        val DEFAULT = ToolbarLayout(listOf(
            ToolbarKey.DEFAULT_ROW1.map { ToolbarItem.BuiltIn(it) },
            ToolbarKey.DEFAULT_ROW2.map { ToolbarItem.BuiltIn(it) },
        ))

        fun fromJson(json: String): ToolbarLayout {
            return try {
                val arr = JSONArray(json)
                val rows = (0 until arr.length()).map { i ->
                    val rowArr = arr.getJSONArray(i)
                    (0 until rowArr.length()).mapNotNull { j ->
                        when (val elem = rowArr.get(j)) {
                            is String -> ToolbarKey.fromId(elem)?.let { ToolbarItem.BuiltIn(it) }
                            is JSONObject -> {
                                val label = elem.optString("label", "")
                                val send = elem.optString("send", "")
                                if (label.isNotEmpty() && send.isNotEmpty()) {
                                    ToolbarItem.Custom(label, send)
                                } else null
                            }
                            else -> null
                        }
                    }
                }
                ToolbarLayout(rows)
            } catch (_: Exception) {
                DEFAULT
            }
        }

        /**
         * Migrate from legacy comma-separated row1/row2 format.
         */
        fun fromLegacy(row1: String, row2: String): ToolbarLayout {
            return ToolbarLayout(listOf(
                ToolbarKey.fromIdString(row1).map { ToolbarItem.BuiltIn(it) },
                ToolbarKey.fromIdString(row2).map { ToolbarItem.BuiltIn(it) },
            ))
        }

        /**
         * Validate JSON and return an error message, or null if valid.
         */
        fun validate(json: String): String? {
            return try {
                val arr = JSONArray(json)
                if (arr.length() == 0) return "Layout must have at least one row"
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONArray(i)
                        ?: return "Row ${i + 1} is not an array"
                    for (j in 0 until row.length()) {
                        val elem = row.get(j)
                        when (elem) {
                            is String -> {
                                if (ToolbarKey.fromId(elem) == null) {
                                    return "Unknown key ID: \"$elem\""
                                }
                            }
                            is JSONObject -> {
                                if (!elem.has("label")) return "Custom key at row ${i + 1}, position ${j + 1} missing \"label\""
                                if (!elem.has("send")) return "Custom key at row ${i + 1}, position ${j + 1} missing \"send\""
                            }
                            else -> return "Invalid element at row ${i + 1}, position ${j + 1}"
                        }
                    }
                }
                null
            } catch (e: Exception) {
                "Invalid JSON: ${e.message}"
            }
        }
    }
}
