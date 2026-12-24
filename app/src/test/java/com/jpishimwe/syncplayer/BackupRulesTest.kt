package com.jpishimwe.syncplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Nothing may be restored onto a new install (#180). Reads the sources, relative to `app/`. */
class BackupRulesTest {
    private val everyDomain =
        setOf(
            "root",
            "file",
            "database",
            "sharedpref",
            "external",
            "device_root",
            "device_file",
            "device_database",
            "device_sharedpref",
        )

    private fun parse(path: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(File(path))
            .documentElement

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    @Test
    fun `cloud backup is off and the extraction rules are wired in`() {
        val application = parse("src/main/AndroidManifest.xml").children("application").single()

        assertEquals("false", application.getAttribute("android:allowBackup"))
        assertEquals(
            "@xml/data_extraction_rules",
            application.getAttribute("android:dataExtractionRules"),
        )
    }

    @Test
    fun `cloud backup and device transfer both exclude every domain`() {
        val rules = parse("src/main/res/xml/data_extraction_rules.xml")

        for (tag in listOf("cloud-backup", "device-transfer")) {
            val section = rules.children(tag).single()
            val excludedWhole =
                section
                    .children("exclude")
                    .filter { it.getAttribute("path") == "." }
                    .map { it.getAttribute("domain") }
                    .toSet()

            assertEquals(everyDomain, excludedWhole, "$tag must exclude the whole of every domain")
            // One include would switch the section to "only what is listed".
            assertEquals(0, section.children("include").size, "$tag must include nothing")
        }
    }
}
