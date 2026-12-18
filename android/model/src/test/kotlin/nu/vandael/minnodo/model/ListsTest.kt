package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ListsTest {
    private val completedAt = "2026-12-14T09:30:00.000Z"

    @Test
    fun `shows important tasks on top, then the list order, without completed tasks`() {
        val tasks =
            listOf(
                aTask("t1", "l").copy(position = "a0"),
                aTask("t2", "l", important = true).copy(position = "a1"),
                aTask("t3", "l").copy(position = "Zz"),
                aTask("t4", "l", completedAt = completedAt).copy(position = "a2"),
            )
        assertEquals(listOf("t2", "t3", "t1"), Lists.openTasks(tasks).map { it.id })
        assertEquals(listOf("t3", "t1", "t2"), Lists.openTasks(tasks, starredToTop = false).map { it.id })
    }

    @Test
    fun `shows the most recently completed first`() {
        val tasks =
            listOf(
                aTask("t1", "l", completedAt = "2026-12-14T09:30:00.000Z"),
                aTask("t2", "l", completedAt = "2026-12-14T09:31:00.000Z"),
                aTask("t3", "l"),
            )
        assertEquals(listOf("t2", "t1"), Lists.completedTasks(tasks).map { it.id })
    }

    @Test
    fun `adds at the start or the end of every task, completed ones included`() {
        assertEquals("a0", Lists.positionAtStart(emptyList()))
        assertEquals("a0", Lists.positionAtEnd(emptyList()))
        val tasks =
            listOf(
                aTask("t1", "l").copy(position = "a3"),
                aTask("t2", "l", completedAt = completedAt).copy(position = "a7"),
                aTask("t3", "l", completedAt = completedAt).copy(position = "a1"),
                aTask("t4", "l").copy(position = "a5"),
            )
        assertEquals("a0", Lists.positionAtStart(tasks))
        assertEquals("a8", Lists.positionAtEnd(tasks))
    }

    @Test
    fun `puts the steps of a task in their order`() {
        val steps = listOf(aStep("s1", "t").copy(position = "a2"), aStep("s2", "t").copy(position = "a0"), aStep("s3", "t").copy(position = "a1"))
        assertEquals(listOf("s2", "s3", "s1"), Lists.sortSteps(steps).map { it.id })
    }

    @Test
    fun `counts the steps of each task, and those done`() {
        val counts =
            Lists.stepCounts(
                listOf(aStep("s1", "t1", done = true), aStep("s2", "t1"), aStep("s3", "t1"), aStep("s4", "t2")),
            )
        assertEquals(Lists.StepCount(done = 1, total = 3), counts["t1"])
        assertEquals(Lists.StepCount(done = 0, total = 1), counts["t2"])
        assertFalse("t3" in counts)
    }
}
