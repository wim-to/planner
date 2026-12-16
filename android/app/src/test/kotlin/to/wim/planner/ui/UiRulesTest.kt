package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the rules in docs/ui-rules.md: every screen builds its fields, choices, dates and row
 * actions from the shared components, so one screen can't drift from the others again. A failure
 * names the file and line; fix the screen (use the shared component), don't widen the list here.
 */
class UiRulesTest {
    // Unit tests run in the app module's folder.
    private val ui = File("src/main/kotlin/to/wim/planner/ui")
    private val res = File("src/main/res")

    /** The item forms: full-screen editors, bottom sheets and the rows in Taken and Tijd. */
    private val forms = listOf("dialogs", "tasks", "time").map { File(ui, it) } + File(ui, "components/ExtraFieldInput.kt")

    private fun kt(roots: List<File>) = roots.flatMap { r -> if (r.isFile) listOf(r) else r.walk().filter { it.extension == "kt" }.toList() }

    /** Every line of [files] that matches [pattern], as "file:line: text", leaving out comments. */
    private fun hits(files: List<File>, pattern: Regex): List<String> = files.flatMap { f ->
        f.readLines().mapIndexedNotNull { i, line ->
            val code = line.substringBefore("//").trim()
            if (code.startsWith("*") || code.startsWith("/*")) null
            else if (pattern.containsMatchIn(code)) "${f.path.substringAfter("src/main/")}:${i + 1}: ${line.trim()}" else null
        }
    }

    private fun assertNone(what: String, found: List<String>) =
        assertTrue("$what (docs/ui-rules.md):\n" + found.joinToString("\n"), found.isEmpty())

    @Test
    fun `callbacks are lambdas, not references to a local function`() {
        // A Compose button handed `::save` kept the form as it was first drawn: an event saved with
        // the start it had before the date and time were changed (an AI tester, 2026-12-10).
        assertNone("A callback is a reference to a local function; use { save() }", hits(kt(listOf(ui)), Regex("""=\s*::[a-z]\w*\s*[,)]""")))
    }

    @Test
    fun `a lazy list in a full-screen dialog has a bounded height`() {
        // FullScreenDialog's page scrolls; a LazyColumn in it without a maximum height is measured
        // with an infinite height and crashes the app (picking training types, Wim 2026-12-14).
        val files = kt(listOf(ui)).filter { f -> f.name != "Common.kt" && f.readText().contains("FullScreenDialog(") }
        val found = hits(files, Regex("""\bLazy(Column|VerticalGrid|VerticalStaggeredGrid)\(""")).filter { !it.contains("heightIn(max") }
        assertNone("A lazy list in a full-screen dialog without heightIn(max = …); use a Column", found)
    }

    @Test
    fun `a choice of two is connected buttons, not a drop-down`() {
        // "Two or three options": Bezet / Beschikbaar and other yes-or-no choices are ConnectedChoice
        // or ConnectedRow, never a ChoiceRow or ChoiceField over listOf(false, true) (audit 2026-12-14).
        val found = kt(listOf(ui)).flatMap { f ->
            val text = f.readText()
            Regex("""\b(ChoiceRow|ChoiceField)\((?:(?!\n\s*\)).)*?options = listOf\((false, true|true, false|TaskSource\.DEADLINE, TaskSource\.PLANNING)\)""", RegexOption.DOT_MATCHES_ALL)
                .findAll(text).map { "${f.path.substringAfter("src/main/")}:${text.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }.toList()
        }
        assertNone("A choice of two is a drop-down; use ConnectedRow or ConnectedChoice", found)
    }

    @Test
    fun `a field value is cleared in its own picker, never with a cross beside it`() {
        // Wim, 2026-12-16: clearing must not happen by accident. Date and time: Wissen in the picker
        // (DateText / TimeText onClear); a linked task: Geen taak in the TaskPicker. Search boxes keep their ✕.
        val found = hits(kt(listOf(ui)), Regex("""action_clear\)\)\s*\{\s*IconButton\(onClick = \{ (values\[|onChange\()"""))
        assertNone("A ✕ beside a field value clears it; clear it in the picker instead", found)
    }

    @Test
    fun `forms have no boxed text fields`() {
        // Title = PlainField as the heading; other text = PlainField in a FormRow or SheetRow.
        assertNone("A form uses an outlined or filled text field", hits(kt(forms), Regex("""\b(Outlined)?TextField\(""")))
    }

    @Test
    fun `dates and times in forms are text, not buttons`() {
        // DateText / TimeText at the end of the row. DatePickerButton stays for a date standing on its own (a filter's range, Tijd's period).
        val allowed = setOf("PanelFilterSheet.kt", "TimeScreen.kt")
        val found = hits(kt(forms).filter { it.name !in allowed }, Regex("""\b(DatePickerButton|TimePickerButton)\("""))
        assertNone("A form shows a date or time as a button", found)
    }

    @Test
    fun `every choice is a ChoiceField or MenuRow`() {
        // One look: the name small above the value, the arrow at the end, the whole row opens the menu.
        val found = hits(kt(listOf(ui)).filter { it.name != "Common.kt" }, Regex("""\bExposedDropdownMenuBox\b"""))
        assertNone("A screen builds its own dropdown field", found)
    }

    @Test
    fun `every list of options goes through OptionsMenu, so a long one is searchable`() {
        // OptionsMenu adds the search field above more than OptionSearch.SEARCH_ABOVE options. A plain
        // DropdownMenu stays only for the fixed action menus: the calendar's view button, an event's
        // "more" actions and a block's long-press menu. A new menu over data must use OptionsMenu.
        val actionMenus = mapOf("Common.kt" to 1, "MainScreen.kt" to 1, "EventDialog.kt" to 1, "TimeGrid.kt" to 1)
        val counts = kt(listOf(ui)).associate { f -> f.name to hits(listOf(f), Regex("""\bDropdownMenu\(""")).size }.filterValues { it > 0 }
        val extra = counts.filter { (name, n) -> n > (actionMenus[name] ?: 0) }
        assertTrue("A plain DropdownMenu lists options; use OptionsMenu (or ChoiceField, ChoiceRow, MenuRow) (docs/ui-rules.md): $extra", extra.isEmpty())
    }

    @Test
    fun `row actions are plain icon buttons`() {
        // Start on a task row and on a Tijd row look the same.
        val rows = kt(listOf(File(ui, "tasks"), File(ui, "time")))
        assertNone("A list row uses a filled icon button", hits(rows, Regex("""\bFilled(Tonal)?IconButton\(""")))
    }

    @Test
    fun `forms have no dividers`() {
        // Groups of tiles are set apart by space (FormDivider), not lines.
        assertNone("A form draws a divider line", hits(kt(forms), Regex("""\b(Horizontal|Vertical)?Divider\(""")))
    }

    @Test
    fun `text sizes and weights come from the type scale`() {
        // MaterialTheme.typography, not a size or weight per screen. The calendar grids are drawn by hand and keep theirs.
        val screens = kt(listOf(ui)).filter { "/calendar/" !in it.path && "/theme/" !in it.path }
        assertNone("A screen sets its own text size or weight", hits(screens, Regex("""\bfontSize\s*=|\bfontWeight\s*=|\b\d+(\.\d+)?\.sp\b""")))
    }

    @Test
    fun `colours come from the theme`() {
        val screens = kt(listOf(ui)).filter { "/theme/" !in it.path && it.name != "Common.kt" }
        assertNone("A screen sets a colour of its own", hits(screens, Regex("""\bColor\(0x""")))
    }

    @Test
    fun `shared words stay the same`() {
        // CLAUDE.md, Shared wording, and docs/ui-rules.md, Words.
        val nl = File(res, "values-nl/strings.xml").readText()
        val banned = listOf(">Bewaren<", ">Starttijd<", ">Eindtijd<")
        val found = banned.filter { it in nl }
        assertTrue("Dutch strings use a word the rules replaced: $found", found.isEmpty())
    }

    @Test
    fun `every item names its project with the one project line`() {
        // Dot, project name, the service's icon, under the title: the same on a task, a time entry and a Toggl entry (ProjectLine in Common.kt).
        val items = listOf("TaskDialog.kt", "TimeDialogs.kt", "TogglEntryDialog.kt").map { File(ui, "dialogs/$it") }
        val missing = items.filter { "ProjectLine(" !in it.readText() }.map { it.name }
        assertTrue("An item screen shows its project without ProjectLine: $missing", missing.isEmpty())
    }

    @Test
    fun `row details are an icon and a value, not a sentence`() {
        // A planned task shows the calendar-check icon and the day, not "Ingepland op …".
        val nl = File(res, "values-nl/strings.xml").readText()
        assertTrue("Dutch strings say \"Ingepland op\"", "Ingepland op" !in nl)
    }

    @Test
    fun `no question words as labels`() {
        // Wim, 2026-12-06: "Wanneer", "Waar" and the like are no labels. A row names its field
        // ("Planning", "Deadline", "Locatie") or shows only its value, as an appointment's date.
        val words = setOf(
            "when", "where", "who", "what", "how", "why",
            "wanneer", "waar", "wie", "wat", "hoe", "waarom",
            "wann", "wo", "wer", "was", "wie", "warum",
            "quand", "où", "qui", "quoi", "comment", "pourquoi",
            "cuándo", "dónde", "quién", "qué", "cómo", "por qué",
            "quando", "dove", "chi", "cosa", "come", "perché",
        )
        val string = Regex("""<string name="([^"]+)">([^<]*)</string>""")
        val found = res.listFiles().orEmpty().filter { it.name.startsWith("values") }.mapNotNull { File(it, "strings.xml").takeIf(File::exists) }.flatMap { f ->
            string.findAll(f.readText()).filter { m -> m.groupValues[2].trim().trimEnd('?', ':').lowercase() in words }
                .map { m -> "${f.parentFile.name}/strings.xml: ${m.groupValues[1]} = ${m.groupValues[2]}" }.toList()
        }
        assertNone("A string is only a question word", found)
    }

    @Test
    fun `task sources and time tracking sit in the same card`() {
        // Wim, 2026-12-06: "De taken staan in een kader maar de tijdsregistraties niet". Every
        // task source and both kinds of time tracking (a Notion database, Toggl Track) are a SourceCard.
        val src = File(ui, "settings/ProjectEditor.kt").readText()
        val cards = listOf("NotionSourceRow", "ClickUpSourceRow", "GoogleTasksSourceRow", "TimeConfigEditor", "TogglConfigEditor", "TogglSetUp")
        val loose = cards.filter { name ->
            val start = src.indexOf("private fun $name(")
            val end = src.indexOf("\n@Composable", start + 1).let { if (it < 0) src.length else it }
            start < 0 || !src.substring(start, end).contains("SourceCard(")
        }
        assertNone("Put these in SourceCard", loose)
    }

    @Test
    fun `a project's routine databases and categories look like its task sources`() {
        // Wim, 2026-12-16: "Op mobiel ziet het beheer van routines er anders uit dan takendatabases".
        // The heading carries the Add menu and every database and category is a SourceCard.
        val src = File(ui, "routines/RoutinesSettings.kt").readText()
        fun body(name: String): String {
            val start = src.indexOf("fun $name(")
            if (start < 0) return ""
            val end = src.indexOf("\n@Composable", start + 1).let { if (it < 0) src.length else it }
            return src.substring(start, end)
        }
        val loose = listOf("ProjectRoutinesPage", "ProjectRoutineCategories").filter { !body(it).contains("SourceCard(") }
        assertNone("Put these in SourceCard", loose)
        assertTrue("Project › Routines adds through SourcesAddMenu", body("ProjectRoutinesPage").contains("SourcesAddMenu("))
    }

    @Test
    fun `every task source starts with its own colour and a routine database has no category filter`() {
        // Wim, 2026-12-16: a task source gets a colour over its project's, as a routine category;
        // the Categories choice per routine database was not needed.
        val src = File(ui, "settings/ProjectEditor.kt").readText()
        val missing = listOf("NotionSourceRow", "ClickUpSourceRow", "GoogleTasksSourceRow").filter { name ->
            val start = src.indexOf("private fun $name(")
            val end = src.indexOf("\n@Composable", start + 1).let { if (it < 0) src.length else it }
            start < 0 || !src.substring(start, end).contains("SourceColorRow(")
        }
        assertNone("Give these a SourceColorRow", missing)
        val routines = File(ui, "routines/RoutinesSettings.kt").readText()
        assertTrue("No category filter on a routine database", !routines.contains("MultiChoiceField("))
    }

    @Test
    fun `the summary folds without gaps between children that vanish`() {
        // Wim, 2026-12-16: the card jumped after folding. A spacedBy gap next to an AnimatedVisibility
        // disappears at once when the fold ends; the gaps belong inside what folds.
        val src = File(ui, "components/StatsStrip.kt").readText()
        assertTrue("StatsStrip has no spacedBy around its folding parts", !src.contains("Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy("))
        assertTrue("The fold's size does not bounce", src.contains("Spring.DampingRatioNoBouncy"))
    }
}
