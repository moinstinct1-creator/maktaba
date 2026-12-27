package app.maktaba.reader.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a repair may do to a book's own file: nothing on a guess, never a file that opens, and never
 * a file written over before it has been moved out of the way.
 */
class RepairTest {

    @Test
    fun aFileThatOpensIsNeverTouched() {
        assertEquals(Library.Repair.NONE, repairFor(hasFile = true, readable = true, hasBackup = true))
    }

    @Test
    fun noCopyMeansNoRepair() {
        assertEquals(Library.Repair.NONE, repairFor(hasFile = true, readable = false, hasBackup = false))
        assertEquals(Library.Repair.NONE, repairFor(hasFile = false, readable = false, hasBackup = false))
    }

    @Test
    fun aMissingFileIsWrittenAgain() {
        assertEquals(Library.Repair.WRITE, repairFor(hasFile = false, readable = false, hasBackup = true))
    }

    @Test
    fun aFileThatDoesNotOpenIsMovedAsideFirst() {
        assertEquals(
            Library.Repair.MOVE_ASIDE,
            repairFor(hasFile = true, readable = false, hasBackup = true),
        )
    }
}
