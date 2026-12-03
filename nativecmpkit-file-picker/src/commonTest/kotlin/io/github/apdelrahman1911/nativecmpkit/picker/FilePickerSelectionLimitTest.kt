package io.github.apdelrahman1911.nativecmpkit.picker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

class FilePickerSelectionLimitTest {
    @Test
    fun multipleRejectsZeroAndNegativeLimits() {
        assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(0) }
        assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(-1) }
        assertFailsWith<IllegalArgumentException> { FilePickerSelectionMode.Multiple(Int.MIN_VALUE) }
    }

    @Test
    fun multiplePreservesPositiveAndUnlimitedLimits() {
        assertNull(FilePickerSelectionMode.Multiple().maxItems)
        assertNull(FilePickerSelectionMode.Multiple.maxItems)
        assertNull(FilePickerSelectionMode.Multiple.resultLimit())
        assertEquals(1, FilePickerSelectionMode.Multiple(1).resultLimit())
        assertEquals(2, FilePickerSelectionMode.Multiple(2).resultLimit())
        assertEquals(Int.MAX_VALUE, FilePickerSelectionMode.Multiple(Int.MAX_VALUE).resultLimit())
    }

    @Test
    fun oneUsesSingleSelectionWhileLargerAndUnlimitedModesAllowMultiple() {
        assertFalse(FilePickerSelectionMode.Single.allowsMultipleSelection())
        assertFalse(FilePickerSelectionMode.Multiple(1).allowsMultipleSelection())
        for (limit in listOf(null, 2, Int.MAX_VALUE)) {
            assertTrue(FilePickerSelectionMode.Multiple(limit).allowsMultipleSelection())
        }
    }

    @Test
    fun selectionModesPreserveOrderAndTruncateToTheResultLimit() {
        val items = listOf("a", "b", "c")
        assertEquals(1, FilePickerSelectionMode.Single.resultLimit())
        assertEquals(listOf("a"), items.limitedTo(FilePickerSelectionMode.Single))
        assertEquals(listOf("a"), items.limitedTo(FilePickerSelectionMode.Multiple(1)))
        assertEquals(listOf("a", "b"), items.limitedTo(FilePickerSelectionMode.Multiple(2)))
        assertEquals(items, items.limitedTo(FilePickerSelectionMode.Multiple(Int.MAX_VALUE)))
        assertEquals(items, items.limitedTo(FilePickerSelectionMode.Multiple))
        assertEquals(emptyList(), emptyList<String>().limitedTo(FilePickerSelectionMode.Single))
    }
}
