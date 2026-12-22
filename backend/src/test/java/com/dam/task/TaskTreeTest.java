package com.dam.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dam.task.TaskTree.Layout;
import com.dam.task.TaskTree.Node;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TaskTreeTest {

    private static LocalDateTime day(int d) {
        return LocalDateTime.of(2026, 1, d, 9, 0);
    }

    /** parent 0 means top level. */
    private static Node node(long id, long parent, int position, Integer start, Integer finish) {
        return new Node(id, parent == 0 ? null : parent, position, start == null ? null : day(start), finish == null ? null : day(finish),
                false);
    }

    private static Map<Long, Layout> byId(List<Layout> layout) {
        return layout.stream().collect(Collectors.toMap(Layout::id, Function.identity()));
    }

    @Test
    void numbersTheOutlineDepthFirstInSiblingOrder() {
        // Positions are deliberately out of insertion order: 3 comes before 2 under parent 1.
        List<Layout> layout = TaskTree.layout(List.of(
                node(1, 0, 0, null, null),
                node(2, 1, 1, 5, 6),
                node(3, 1, 0, 1, 2),
                node(4, 0, 1, 7, 8),
                node(5, 3, 0, 1, 1)));

        assertEquals(List.of(1L, 3L, 5L, 2L, 4L), layout.stream().map(Layout::id).toList(), "depth-first order");
        Map<Long, Layout> t = byId(layout);
        assertEquals("1", t.get(1L).wbs());
        assertEquals("1.1", t.get(3L).wbs());
        assertEquals("1.1.1", t.get(5L).wbs());
        assertEquals("1.2", t.get(2L).wbs());
        assertEquals("2", t.get(4L).wbs());
        assertEquals(3, t.get(5L).level());
        assertEquals(List.of(1, 2, 3, 4, 5), layout.stream().map(Layout::seq).toList());
    }

    @Test
    void aTaskWithChildrenIsASummaryAndRollsUpTheirDates() {
        List<Layout> layout = TaskTree.layout(List.of(
                node(1, 0, 0, 20, 21),
                node(2, 1, 0, 5, 10),
                node(3, 1, 1, 8, 15),
                node(4, 1, 2, null, null)));
        Map<Long, Layout> t = byId(layout);

        assertTrue(t.get(1L).summary());
        assertFalse(t.get(2L).summary());
        assertEquals(day(5), t.get(1L).start(), "earliest child start, own dates ignored");
        assertEquals(day(15), t.get(1L).finish(), "latest child finish");
        assertEquals(0, new BigDecimal("11").compareTo(t.get(1L).durationDays()), "5th to 15th inclusive");
    }

    @Test
    void nestedSummariesRollUpThroughEachLevel() {
        Map<Long, Layout> t = byId(TaskTree.layout(List.of(
                node(1, 0, 0, null, null),
                node(2, 1, 0, null, null),
                node(3, 2, 0, 3, 4),
                node(4, 1, 1, 10, 12))));

        assertEquals(day(3), t.get(2L).start());
        assertEquals(day(3), t.get(1L).start());
        assertEquals(day(12), t.get(1L).finish());
    }

    @Test
    void aSummaryWithNoDatedChildrenHasNoDates() {
        Map<Long, Layout> t = byId(TaskTree.layout(List.of(
                node(1, 0, 0, null, null), node(2, 1, 0, null, null))));

        assertNull(t.get(1L).start());
        assertNull(t.get(1L).finish());
        assertNull(t.get(1L).durationDays());
    }

    @Test
    void leavesKeepTheirOwnDates() {
        Map<Long, Layout> t = byId(TaskTree.layout(List.of(node(1, 0, 0, 2, 4))));

        assertFalse(t.get(1L).summary());
        assertEquals(day(2), t.get(1L).start());
        assertEquals(day(4), t.get(1L).finish());
    }
}
