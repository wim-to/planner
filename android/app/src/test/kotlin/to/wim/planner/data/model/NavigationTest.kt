package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The three places and links into the app (docs/redesign/step4-6.md section 2; Windows: lib/navigation.js). */
class NavigationTest {
    @Test fun `2 links - places, the three Alle pages and a project page`() {
        assertEquals(NavTarget(Place.TODAY), Navigation.target("place:today"))
        assertEquals(NavTarget(Place.PLAN), Navigation.target("place:plan"))
        assertEquals(NavTarget(Place.OVERVIEW), Navigation.target("place:overview"))
        assertEquals(NavTarget(Place.OVERVIEW, PlacePage.All(PlacePage.Kind.ROUTINES)), Navigation.target("overview:routines"))
        assertEquals(NavTarget(Place.OVERVIEW, PlacePage.ProjectPage("p1")), Navigation.target("project:p1"))
        assertNull(Navigation.target("place:elders"))
        assertNull(Navigation.target("project:"))
        assertNull(Navigation.target("task:abc"))
    }

    @Test fun `2 links - the old ones map as in mobile-proposal 3_6 item 10`() {
        assertEquals(NavTarget(Place.OVERVIEW, PlacePage.All(PlacePage.Kind.TASKS)), Navigation.target("tab:tasks"))
        assertEquals(NavTarget(Place.OVERVIEW), Navigation.target("tab:time"))
        assertEquals(NavTarget(Place.TODAY), Navigation.target("tab:routines"))
        assertEquals(NavTarget(Place.PLAN), Navigation.target("tab:calendar"))
        assertEquals(NavTarget(Place.PLAN), Navigation.target("main:calendar"))
        assertEquals(NavTarget(Place.OVERVIEW), Navigation.target("overview:"))
        assertEquals(NavTarget(Place.PLAN, day = LocalDate.of(2026, 12, 15)), Navigation.target("day:2026-12-15"))
        assertNull(Navigation.target("day:morgen"))
    }

    @Test fun `2 start - Weergave Startscherm, Vandaag by default`() {
        assertEquals(Place.TODAY, Place.home(PlannerSettings()))
        assertEquals(Place.PLAN, Place.home(PlannerSettings(home = "plan")))
    }

    @Test fun `2 search - projects by name, routines by their own or their project's name`() {
        val projects = listOf(Project("p1", "Gezondheid", "#33B679"), Project("p2", "Klant X", "#3F51B5"))
        val routines = listOf(Routine(id = "r1", name = "Vitamines", project = "gezondheid"), Routine(id = "r2", name = "Backup", project = "Klant X"))
        assertEquals(listOf("p1") to listOf("r1"), Navigation.search("gezond", projects, routines).let { (p, r) -> p.map { it.id } to r.map { it.id } })
        assertEquals(emptyList<String>() to listOf("r1"), Navigation.search("vita", projects, routines).let { (p, r) -> p.map { it.id } to r.map { it.id } })
        assertEquals(listOf("p2") to listOf("r2"), Navigation.search("klant", projects, routines).let { (p, r) -> p.map { it.id } to r.map { it.id } })
        assertEquals(emptyList<Project>() to emptyList<Routine>(), Navigation.search("  ", projects, routines))
    }

    @Test fun `2 plus - the kind that fits the place, the timer bar off Vandaag`() {
        assertEquals(NewKind.EVENT, Navigation.plusKind(Place.PLAN, true))
        assertEquals(NewKind.TASK, Navigation.plusKind(Place.TODAY, true))
        assertEquals(NewKind.TIMER, Navigation.plusKind(Place.OVERVIEW, true))
        assertEquals(NewKind.EVENT, Navigation.plusKind(Place.OVERVIEW, false))
        assertFalse(Navigation.timerBar(Place.TODAY, null))
        assertTrue(Navigation.timerBar(Place.TODAY, PlacePage.ProjectPage("p")))
        assertTrue(Navigation.timerBar(Place.PLAN, null))
    }
}
