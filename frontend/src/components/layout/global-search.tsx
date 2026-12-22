"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { ROUTES } from "@/config/routes";
import { projectsApi, queryKeys } from "@/lib/api/endpoints";
import { errorMessage } from "@/lib/format";
import { ui } from "@/styles/classes";

const MIN_LENGTH = 2;
const MAX_PROJECTS = 5;
const TYPING_PAUSE_MS = 250;

/** Finds projects by title and tasks by name or WBS number. */
export function GlobalSearch() {
  const [text, setText] = useState("");
  const [open, setOpen] = useState(false);
  const input = useRef<HTMLInputElement>(null);
  const [term, setTerm] = useState("");
  useEffect(() => {
    const timer = setTimeout(() => setTerm(text.trim()), TYPING_PAUSE_MS);
    return () => clearTimeout(timer);
  }, [text]);
  const enabled = open && term.length >= MIN_LENGTH;

  const projects = useQuery({ queryKey: queryKeys.projects, queryFn: projectsApi.list, enabled });
  const tasks = useQuery({
    queryKey: queryKeys.taskSearch(term),
    queryFn: () => projectsApi.searchTasks(term),
    enabled,
  });
  const foundProjects = (projects.data ?? [])
    .filter((project) => project.title.toLowerCase().includes(term.toLowerCase()))
    .slice(0, MAX_PROJECTS);
  const foundTasks = tasks.data ?? [];
  const error = projects.error ?? tasks.error;
  const loading = projects.isPending || tasks.isPending;

  function close() {
    setOpen(false);
    setText("");
  }

  return (
    <div
      role="search"
      className={ui.search}
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) {
          setOpen(false);
        }
      }}
      onKeyDown={(event) => {
        if (event.key === "Escape") {
          input.current?.focus();
          setOpen(false);
        }
      }}
    >
      <label className={ui.searchBox}>
        <svg
          aria-hidden="true"
          className={ui.searchIcon}
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
        >
          <circle cx="11" cy="11" r="7" />
          <path d="M20 20l-3.5-3.5" />
        </svg>
        <input
          ref={input}
          type="search"
          className={ui.searchInput}
          aria-label="Search projects and tasks"
          placeholder="Search projects and tasks"
          value={text}
          onFocus={() => setOpen(true)}
          onChange={(event) => {
            setText(event.target.value);
            setOpen(true);
          }}
        />
      </label>
      {enabled ? (
        // tabIndex keeps focus inside when the panel itself is clicked, so it does not close.
        <div className={ui.searchResults} tabIndex={-1}>
          {foundProjects.length > 0 ? <div className={ui.searchHeading}>Projects</div> : null}
          {foundProjects.map((project) => (
            <Link key={project.id} href={ROUTES.project(project.id)} className={ui.searchLink} onClick={close}>
              {project.title}
            </Link>
          ))}
          {foundTasks.length > 0 ? <div className={ui.searchHeading}>Tasks</div> : null}
          {foundTasks.map((task) => (
            <Link
              key={task.id}
              href={ROUTES.projectTask(task.projectId, task.id)}
              className={ui.searchLink}
              onClick={close}
            >
              {task.wbs} {task.name}
              <div className={ui.noteText}>{task.projectTitle}</div>
            </Link>
          ))}
          {error ? (
            <p className={ui.searchNote}>{errorMessage(error)}</p>
          ) : loading ? (
            <p className={ui.searchNote}>Searching…</p>
          ) : foundProjects.length + foundTasks.length === 0 ? (
            <p className={ui.searchNote}>Nothing found.</p>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
