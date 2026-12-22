package com.dam.task;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Keeps the derived parts of a project's task tree in step with what admins type in. Only parent and sibling
 * position are typed; the outline code (WBS), depth, display order, summary flag, summary dates and the project
 * finish all follow from them, and percent complete is rolled up afterwards by {@link ProgressRollup}.
 */
@Component
public class TaskTree {

    /** The typed-in part of a task. */
    public record Node(long id, Long parentId, int position, LocalDateTime start, LocalDateTime finish, boolean milestone) {}

    /**
     * The derived part. For a summary, start, finish and durationDays are rolled up from its children (null when
     * none has dates); for a leaf, they are the task's own start and finish and durationDays is null (unchanged).
     */
    public record Layout(long id, int seq, String wbs, int level, boolean summary, LocalDateTime start,
            LocalDateTime finish, BigDecimal durationDays) {}

    private final TaskRepository tasks;
    private final ProgressRollup rollup;

    TaskTree(TaskRepository tasks, ProgressRollup rollup) {
        this.tasks = tasks;
        this.rollup = rollup;
    }

    /** Depth-first, in sibling order. Tasks that cannot be reached from a top-level task are left out. */
    public static List<Layout> layout(List<Node> nodes) {
        Map<Long, List<Node>> children = new HashMap<>();
        for (Node node : nodes) {
            children.computeIfAbsent(node.parentId(), k -> new ArrayList<>()).add(node);
        }
        Comparator<Node> order = Comparator.comparingInt(Node::position).thenComparingLong(Node::id);
        children.values().forEach(list -> list.sort(order));

        List<Layout> out = new ArrayList<>();
        walk(null, "", 1, children, out);
        List<Layout> numbered = new ArrayList<>(out.size());
        for (int i = 0; i < out.size(); i++) {
            Layout l = out.get(i);
            numbered.add(new Layout(l.id(), i + 1, l.wbs(), l.level(), l.summary(), l.start(), l.finish(),
                    l.durationDays()));
        }
        return numbered;
    }

    /** Appends the children of parent and returns their combined {earliest start, latest finish}. */
    private static LocalDateTime[] walk(Long parent, String prefix, int level, Map<Long, List<Node>> children,
            List<Layout> out) {
        LocalDateTime[] span = {null, null};
        List<Node> siblings = children.getOrDefault(parent, List.of());
        for (int i = 0; i < siblings.size(); i++) {
            Node node = siblings.get(i);
            String wbs = prefix.isEmpty() ? String.valueOf(i + 1) : prefix + "." + (i + 1);
            int slot = out.size();
            out.add(null); // reserve the parent's place so it comes before its children
            boolean summary = children.containsKey(node.id());
            LocalDateTime start = node.start();
            LocalDateTime finish = node.finish();
            BigDecimal days = null;
            if (summary) {
                LocalDateTime[] inner = walk(node.id(), wbs, level + 1, children, out);
                start = inner[0];
                finish = inner[1];
                days = start == null || finish == null ? null
                        : BigDecimal.valueOf(ChronoUnit.DAYS.between(start.toLocalDate(), finish.toLocalDate()) + 1);
            }
            out.set(slot, new Layout(node.id(), 0, wbs, level, summary, start, finish, days));
            span[0] = earliest(span[0], start);
            span[1] = latest(span[1], finish);
        }
        return span;
    }

    private static LocalDateTime earliest(LocalDateTime a, LocalDateTime b) {
        return a == null || b != null && b.isBefore(a) ? b : a;
    }

    private static LocalDateTime latest(LocalDateTime a, LocalDateTime b) {
        return a == null || b != null && b.isAfter(a) ? b : a;
    }

    /** Recomputes every derived column of the project's tasks, the project finish date and all percents. */
    public void refresh(long projectId) {
        for (Layout l : layout(tasks.nodes(projectId))) {
            if (l.summary()) {
                tasks.saveSummaryLayout(l);
            } else {
                tasks.saveLeafLayout(l);
            }
        }
        tasks.updateProjectFinish(projectId);
        rollup.recalculate(projectId);
    }
}
