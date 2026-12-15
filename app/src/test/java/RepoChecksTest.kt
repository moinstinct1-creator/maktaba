// The repo's own cases in checks/ run here as tests: each file is a program that prints one line
// per case, so this only starts them and turns a FAIL line, or the non-zero exit they attempt when
// a case fails, into a failing test. What they prove is the arithmetic and the ink file, not the
// screen: nothing here touches a page, a finger or a renderer.

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.PrintStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepoChecksTest {

    private class ExitAttempt(val status: Int) : RuntimeException("exit $status")

    @Suppress("DEPRECATION", "removal")
    private class NoExit : SecurityManager() {
        override fun checkExit(status: Int) {
            throw ExitAttempt(status)
        }

        override fun checkPermission(perm: java.security.Permission?) = Unit
    }

    /** Runs one checks/ file and fails the test if it printed a failing case or tried to exit. */
    private fun runCheck(file: String, args: Array<String> = emptyArray()): String {
        val buffer = ByteArrayOutputStream()
        val real = System.out
        var exit: Int? = null
        System.setOut(PrintStream(buffer, true, "UTF-8"))
        System.setSecurityManager(NoExit())
        try {
            val facade = Class.forName(file)
            // Some files take no arguments and some take an array; ask for whichever is there.
            val noArgs = runCatching { facade.getMethod("main") }.getOrNull()
            if (noArgs != null) noArgs.invoke(null)
            else facade.getMethod("main", Array<String>::class.java).invoke(null, args)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val cause = e.cause
            if (cause is ExitAttempt) exit = cause.status else {
                System.setOut(real)
                println("---- $file (threw) ----")
                print(buffer.toString("UTF-8"))
                throw cause ?: e
            }
        } catch (t: Throwable) {
            System.setOut(real)
            println("---- $file (could not be run) ----")
            print(buffer.toString("UTF-8"))
            println("classpath: " + System.getProperty("java.class.path"))
            throw t
        } finally {
            System.setSecurityManager(null)
            System.setOut(real)
        }
        val text = buffer.toString("UTF-8")
        println("---- $file ----")
        print(text)
        assertTrue("$file printed nothing", text.isNotBlank())
        assertFalse(
            "$file reported a failing case",
            text.lines().any { it.contains("FAIL") },
        )
        assertEquals("$file tried to exit non-zero", null, exit)
        return text
    }

    @Test
    fun thePagePointCasesHold() {
        val out = runCheck("PageTouchCheckKt")
        assertTrue(out.contains("ok   "))
    }

    @Test
    fun theTextHitCasesHold() {
        val out = runCheck("TextHitCheckKt")
        assertTrue(out.contains("ok   "))
    }

    @Test
    fun theInkFileCasesHold() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "ink-check")
        runCheck("InkStoreCheckKt", arrayOf(dir.path))
    }

    @Test
    fun theLockCasesHold() {
        runCheck("LockCheckKt")
    }

    @Test
    fun theMarkerCasesHold() {
        runCheck("MarkerCheckKt")
    }

    @Test
    fun theEyedropperCasesHold() {
        runCheck("ColourCheckKt")
    }

    /** The copies under app/src/test/java/checks must be the candidate's own files, byte for byte. */
    @Test
    fun theCopiedCasesAreTheCandidatesOwn() {
        var dir = java.io.File(System.getProperty("user.dir"))
        while (!java.io.File(dir, "checks").isDirectory && dir.parentFile != null) dir = dir.parentFile
        val source = java.io.File(dir, "checks")
        assertTrue("checks/ not found above " + System.getProperty("user.dir"), source.isDirectory)
        val copies = java.io.File(dir, "app/src/test/java/checks")
        val names = source.listFiles()!!.filter { it.name.endsWith(".kt") }.map { it.name }.sorted()
        assertTrue("no cases copied", names.isNotEmpty())
        for (name in names) {
            val a = java.io.File(source, name).readText()
            val b = java.io.File(copies, name).readText()
            assertEquals("the copy of $name has drifted from checks/$name", a, b)
        }
    }
}
