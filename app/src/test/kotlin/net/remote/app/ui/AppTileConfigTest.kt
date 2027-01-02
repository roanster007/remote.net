package net.remote.app.ui

import java.io.File
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Checks the file that lists the app tiles, so that a mistake in it fails here and not on the phone. */
class AppTileConfigTest {
    private val packageName = Regex("""[A-Za-z]\w*(\.[A-Za-z]\w*)+""")
    private val logo = Regex("""@drawable/[a-z][a-z0-9_]*""")

    /** Returns what is wrong with a tile file, one line per mistake. */
    private fun mistakes(file: InputStream): List<String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val children = (0 until root.childNodes.length).map(root.childNodes::item).filterIsInstance<Element>()
        val packages = children.map { it.getAttribute("package") }
        return buildList {
            if (children.isEmpty()) add("no tiles")
            for (tile in children) {
                val name = tile.getAttribute("name")
                if (tile.tagName != "app") add("<${tile.tagName}> should be <app>")
                if (name.isBlank()) add("a tile has no name")
                if (!packageName.matches(tile.getAttribute("package"))) add("$name: not a package name")
                if (!logo.matches(tile.getAttribute("logo"))) add("$name: logo should be @drawable/file_name")
            }
            packages.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { add("$it is listed twice") }
        }
    }

    @Test
    fun `the tile file has no mistakes`() {
        assertEquals(emptyList<String>(), File("src/main/res/xml/app_tiles.xml").inputStream().use(::mistakes))
    }

    @Test
    fun `mistakes are found`() {
        fun check(tiles: String) = mistakes("<tiles>$tiles</tiles>".byteInputStream())
        val good = """<app name="A" package="com.a" logo="@drawable/a" />"""

        assertEquals(emptyList<String>(), check(good))
        assertEquals(listOf("no tiles"), check(""))
        assertEquals(listOf("com.a is listed twice"), check(good + good))
        assertEquals(listOf("a tile has no name"), check("""<app package="com.a" logo="@drawable/a" />"""))
        assertEquals(listOf("A: not a package name"), check("""<app name="A" package="a b" logo="@drawable/a" />"""))
        assertEquals(1, check("""<app name="A" package="com.a" logo="a.png" />""").size)
        assertTrue(check("""<tile name="A" package="com.a" logo="@drawable/a" />""").single().endsWith("<app>"))
    }
}
