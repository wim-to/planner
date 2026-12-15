package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Twin of windows/src/lib/routineNames.test.js. */
class RoutineNamesTest {
    private val v = RoutineNames.VOCABS

    @Test
    fun `every app language has the names, each column name once per database`() {
        assertEquals(AppLanguage.LANGUAGES.sorted(), v.keys.sorted())
        for ((lang, x) in v) {
            assertEquals(lang, x.props.all.size, x.props.all.toSet().size)
            assertEquals(lang, x.log.all.size, x.log.all.toSet().size)
            assertEquals(7, x.days.size)
            assertEquals(RoutineNames.NL.repeat.keys, x.repeat.keys)
            assertEquals(RoutineNames.NL.period.keys, x.period.keys)
            assertEquals(RoutineNames.NL.state.keys, x.state.keys)
        }
    }

    @Test
    fun `an option or day name means the same in every language`() {
        for ((lang, x) in v) {
            x.repeat.forEach { (k, n) -> assertEquals("$lang $n", k, RoutineNames.optionKey({ it.repeat }, n, "")) }
            x.period.forEach { (k, n) -> assertEquals("$lang $n", k, RoutineNames.optionKey({ it.period }, n, "")) }
            x.state.forEach { (k, n) -> assertEquals("$lang $n", k, RoutineNames.optionKey({ it.state }, n, "")) }
            x.days.forEachIndexed { i, d -> assertEquals("$lang $d", i + 1, RoutineNames.dayNumber(d)) }
        }
        assertEquals("daily", RoutineNames.optionKey({ it.repeat }, "Nope", "daily"))
        assertEquals(0, RoutineNames.dayNumber("Nope"))
    }

    @Test
    fun `a database is read in the language of its columns, a new one follows the app`() {
        for ((lang, x) in v) {
            assertSame(lang, x, RoutineNames.detect(false, Routines.routinesDbProps(x).keys))
            assertSame(lang, x, RoutineNames.detect(true, Routines.logDbProps("x", x).keys))
        }
        assertSame(RoutineNames.NL, RoutineNames.detect(false, emptyList()))
        assertSame(v["en"], RoutineNames.detect(false, listOf("Something"), v.getValue("en")))
        assertSame(v["de"], RoutineNames.forLang("de"))
        assertSame(RoutineNames.NL, RoutineNames.forLang("xx"))
    }

    @Test
    fun `an English database round-trips a routine and a log entry`() {
        val en = v.getValue("en")
        val props = Routines.props(Routine(id = "r1", name = "Vitamins", repeat = "days", days = listOf(1, 3), times = listOf("08:00")), false, en)
        assertEquals("Certain days", props.o("Repeat").o("select").s("name"))
        assertEquals(listOf("Mon", "Wed"), props.o("Days").a("multi_select").map { (it as JsonObject).s("name") })
        val back = Routines.fromPage(jsonOf("id" to "r1", "properties" to props))
        assertEquals("Vitamins", back.name)
        assertEquals("days", back.repeat)
        assertEquals(listOf(1, 3), back.days)
        val log = Routines.logProps(Routine(id = "r1", name = "Vitamins"), RoutineLog("", "", "2026-12-14", "08:00", "skipped", 1), "+01:00", en)
        assertEquals("Skipped", log.o("Status").o("select").s("name"))
        assertEquals("skipped", Routines.logFromPage(jsonOf("id" to "l1", "properties" to log))?.state)
        assertEquals("Moment", Routines.logFilter("2026-12-01", en).let { it as JsonObject }.s("property"))
        assertEquals("Zeitpunkt", Routines.logFilter("2026-12-01", v.getValue("de")).let { it as JsonObject }.s("property"))
    }

    @Test
    fun `a Dutch database stays Dutch, also when picked with another app language`() {
        fun schema(props: JsonObject) = props.map { (name, conf) -> name to (conf as JsonObject).keys.first() }
        assertEquals(emptyList<String>(), Routines.missingProps(false, schema(Routines.routinesDbProps(RoutineNames.NL)), v.getValue("en")))
        val less = schema(Routines.routinesDbProps(v.getValue("fr"))).filter { it.first != "En pause" }
        assertEquals(listOf("En pause"), Routines.missingProps(false, less, v.getValue("en")))
        val it = v.getValue("it")
        assertEquals(Routines.logDbProps("x", it).keys.filter { k -> k != "Health Connect" }, Routines.missingProps(true, emptyList(), it))
    }
}
