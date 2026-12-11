import type { Task } from "@/lib/api/types";

export interface TaskTree {
  /** Rows to show, in order, with every row under a collapsed task left out. */
  visible: Task[];
  /** Ids of tasks that have at least one subtask. */
  parents: Set<number>;
  /** Ids of tasks with a pending progress request somewhere below them. */
  pendingBelow: Set<number>;
}

export function buildTaskTree(tasks: Task[], collapsed: ReadonlySet<number>): TaskTree {
  const byId = new Map(tasks.map((task) => [task.id, task]));
  const parents = new Set<number>();
  for (const task of tasks) {
    if (task.parentId !== null && byId.has(task.parentId)) {
      parents.add(task.parentId);
    }
  }

  function isHidden(task: Task): boolean {
    let parent = task.parentId === null ? undefined : byId.get(task.parentId);
    while (parent) {
      if (collapsed.has(parent.id)) {
        return true;
      }
      parent = parent.parentId === null ? undefined : byId.get(parent.parentId);
    }
    return false;
  }

  const pendingBelow = new Set<number>();
  for (const task of tasks.filter((t) => t.pendingRequest)) {
    let parent = task.parentId === null ? undefined : byId.get(task.parentId);
    while (parent && !pendingBelow.has(parent.id)) {
      pendingBelow.add(parent.id);
      parent = parent.parentId === null ? undefined : byId.get(parent.parentId);
    }
  }

  return { visible: tasks.filter((task) => !isHidden(task)), parents, pendingBelow };
}
