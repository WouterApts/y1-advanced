package y1.advanced.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenceTextTest {
    private fun blocks(name: String) = licenceBlocks(File("src/main/assets/licenses/$name").readText())

    @Test fun gplSectionsBecomeHeadingsAndParagraphsJoin() {
        val gpl = blocks("gpl-3.0.txt")
        val headings = gpl.filterIsInstance<LicenceBlock.Heading>().map { it.text }
        assertEquals("GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007", headings.first())
        assertTrue(listOf("Preamble", "TERMS AND CONDITIONS", "0. Definitions.", "17. Interpretation of Sections 15 and 16.")
            .all { it in headings })
        assertTrue(gpl.filterIsInstance<LicenceBlock.Paragraph>().none { '\n' in it.text || "  " in it.text })
    }

    @Test fun apacheSectionsLeadTheirParagraph() {
        val apache = blocks("apache-2.0.txt")
        val paragraphs = apache.filterIsInstance<LicenceBlock.Paragraph>()
        assertTrue(paragraphs.any { it.lead == "2. Grant of Copyright License." })
        assertTrue(paragraphs.any { it.item && it.text.startsWith("(a) You must give") })
        assertTrue(apache.filterIsInstance<LicenceBlock.Heading>().any { it.text == "1. Definitions." })
    }
}
