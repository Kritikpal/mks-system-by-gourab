"use client";

import { useQuery } from "@tanstack/react-query";
import { X } from "lucide-react";
import { useState, type KeyboardEvent } from "react";
import { Input } from "@/components/ui/input";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import type { TaskMatch } from "@/lib/api/types";
import { ui } from "@/styles/classes";

type Props = {
  id: string;
  projectId: number;
  /** The chosen task's id as text, or "" for none. */
  value: string;
  /** How the chosen task reads, e.g. "1.2 Pour concrete". Shown while the box is not being typed in. */
  selectedLabel: string;
  onChange: (value: string) => void;
  placeholder: string;
  /** Offer only tasks without subtasks. */
  leafOnly?: boolean;
  /** A task that must not be offered, such as the one being edited. */
  excludeId?: number;
};

/**
 * A searchable task picker. The server answers each search with at most five matches, so the list stays short
 * however large the project is. An empty search lists the project's first tasks.
 */
export function TaskCombobox({
  id,
  projectId,
  value,
  selectedLabel,
  onChange,
  placeholder,
  leafOnly = false,
  excludeId,
}: Props) {
  // null while the box is not being typed in; otherwise the text searched for.
  const [typed, setTyped] = useState<string | null>(null);
  const [highlight, setHighlight] = useState(0);
  const open = typed !== null;
  const results = useQuery({
    queryKey: queryKeys.taskPicker(projectId, typed ?? "", leafOnly, excludeId),
    queryFn: () => projectsApi.searchTasks((typed ?? "").trim(), { projectId, leafOnly, excludeId }),
    enabled: open,
  });
  const options: TaskMatch[] = results.data ?? [];
  const listId = `${id}-options`;

  function choose(option: TaskMatch) {
    onChange(String(option.id));
    setTyped(null);
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (!open) {
      return;
    }
    if (event.key === "ArrowDown") {
      event.preventDefault();
      setHighlight((current) => Math.min(current + 1, options.length - 1));
    } else if (event.key === "ArrowUp") {
      event.preventDefault();
      setHighlight((current) => Math.max(current - 1, 0));
    } else if (event.key === "Enter" && options[highlight]) {
      event.preventDefault();
      choose(options[highlight]);
    } else if (event.key === "Escape") {
      setTyped(null);
    }
  }

  return (
    <div className="relative">
      <Input
        id={id}
        role="combobox"
        aria-expanded={open}
        aria-controls={listId}
        aria-autocomplete="list"
        autoComplete="off"
        value={open ? typed : selectedLabel}
        placeholder={placeholder}
        onFocus={() => {
          setTyped("");
          setHighlight(0);
        }}
        onBlur={() => setTyped(null)}
        onChange={(event) => {
          setTyped(event.target.value);
          setHighlight(0);
        }}
        onKeyDown={handleKeyDown}
        className="pr-8"
      />
      {value ? (
        <button
          type="button"
          aria-label="Clear"
          className="absolute top-1/2 right-2 -translate-y-1/2 text-muted-foreground hover:text-foreground"
          onMouseDown={(event) => event.preventDefault()}
          onClick={() => onChange("")}
        >
          <X className={ui.icon} />
        </button>
      ) : null}
      {open ? (
        <ul
          id={listId}
          role="listbox"
          className="absolute z-50 mt-1 w-full overflow-hidden rounded-lg border border-border bg-popover p-1 text-sm shadow-md"
        >
          {options.map((option, index) => (
            <li key={option.id} role="option" aria-selected={index === highlight}>
              <button
                type="button"
                className={`flex w-full min-w-0 items-center gap-2 rounded-md px-2 py-1.5 text-left transition-colors ${
                  index === highlight ? "bg-muted" : "hover:bg-muted"
                }`}
                onMouseDown={(event) => event.preventDefault()}
                onMouseEnter={() => setHighlight(index)}
                onClick={() => choose(option)}
              >
                <span className="shrink-0 font-mono text-xs text-muted-foreground">{option.wbs}</span>
                <span className="truncate">{option.name}</span>
              </button>
            </li>
          ))}
          {results.isSuccess && options.length === 0 ? (
            <li className="px-2 py-1.5 text-muted-foreground">No matching tasks</li>
          ) : null}
        </ul>
      ) : null}
    </div>
  );
}
