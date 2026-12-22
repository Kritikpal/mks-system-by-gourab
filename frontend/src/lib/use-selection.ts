import { useState } from "react";

/** Ids ticked in a table. Rows that are no longer listed stop counting as ticked. */
export function useSelection(selectableIds: number[]) {
  const [ticked, setTicked] = useState<ReadonlySet<number>>(new Set());
  return {
    has: (id: number) => ticked.has(id),
    all: selectableIds.length > 0 && selectableIds.every((id) => ticked.has(id)),
    toggle: (id: number) =>
      setTicked((current) => new Set(current.has(id) ? [...current].filter((other) => other !== id) : [...current, id])),
    toggleAll: (on: boolean) => setTicked(new Set(on ? selectableIds : [])),
    clear: () => setTicked(new Set()),
  };
}
