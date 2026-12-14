package to.wim.planner.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.R
import java.io.File

class DeadlineWordsTest {
    @Test
    fun `rows and chips use the lowercase words, the long form the capitalised ones`() {
        assertEquals(R.string.deadline_today_row, DeadlineWords.today(long = false))
        assertEquals(R.string.deadline_tomorrow_row, DeadlineWords.tomorrow(long = false))
        assertEquals(R.string.deadline_today, DeadlineWords.today(long = true))
        assertEquals(R.string.deadline_tomorrow, DeadlineWords.tomorrow(long = true))
    }

    @Test
    fun `the row words start with a lowercase letter in every language`() {
        val res = File("src/main/res")
        val folders = res.listFiles { f -> f.name == "values" || f.name.startsWith("values-") }!!
            .filter { File(it, "strings.xml").exists() }
        assertTrue(folders.size >= 6)
        for (folder in folders) {
            val xml = File(folder, "strings.xml").readText()
            for (name in listOf("deadline_today_row", "deadline_tomorrow_row")) {
                val text = Regex("<string name=\"$name\">([^<]*)</string>").find(xml)?.groupValues?.get(1)
                    ?: error("$name missing in ${folder.name}")
                assertTrue("$name in ${folder.name}: $text", text.first().isLowerCase())
            }
        }
    }
}
