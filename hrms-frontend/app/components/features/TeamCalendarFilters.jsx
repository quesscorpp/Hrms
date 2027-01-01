"use client";

// HRMS-35  Department, Team and Project dropdowns above the Team Calendar.
// The three lists are linked:
//   - choosing a Department keeps only that department's teams and projects
//   - choosing a Team keeps only that team's projects
//   - choosing a Team or Project also fills the parent dropdowns
//   - "Clear filters" sets all three back to "All"
// `value` is { departmentId, teamId, projectId } (text, "" = all). The calendar sends it to the backend.
import { useEffect, useState } from "react";
import { getDepartmentList, getProjects, getTeams } from "../../../services/teamService.js";

export const NO_FILTERS = { departmentId: "", teamId: "", projectId: "" };
export const hasFilters = (f) => Boolean(f.departmentId || f.teamId || f.projectId);

const selectClass =
  "w-full rounded-lg border border-white/10 bg-[#0f1a2e] px-3 py-2 text-sm text-slate-100 focus:border-sky-500 focus:outline-none";

export default function TeamCalendarFilters({ value, onChange }) {
  const [departments, setDepartments] = useState([]);
  const [teams, setTeams] = useState([]);
  const [projects, setProjects] = useState([]);
  const [loadError, setLoadError] = useState("");

  // one request for each list; the cascading is done in memory
  useEffect(() => {
    let off = false;
    Promise.all([getDepartmentList(), getTeams(), getProjects()])
      .then(([d, t, p]) => {
        if (off) return;
        setDepartments(d);
        setTeams(t);
        setProjects(p);
      })
      .catch((e) => !off && setLoadError(e.message || "Could not load the filters."));
    return () => {
      off = true;
    };
  }, []);

  const same = (a, b) => String(a ?? "") === String(b ?? "");

  const teamOptions = teams.filter((t) => !value.departmentId || same(t.departmentId, value.departmentId));
  const projectOptions = projects.filter(
    (p) =>
      (!value.departmentId || same(p.departmentId, value.departmentId)) &&
      (!value.teamId || same(p.teamId, value.teamId))
  );

  const pickDepartment = (id) => {
    const teamStillValid = teams.some((t) => same(t.id, value.teamId) && (!id || same(t.departmentId, id)));
    const projectStillValid = projects.some((p) => same(p.id, value.projectId) && (!id || same(p.departmentId, id)));
    onChange({
      departmentId: id,
      teamId: teamStillValid ? value.teamId : "",
      projectId: projectStillValid ? value.projectId : "",
    });
  };

  const pickTeam = (id) => {
    const team = teams.find((t) => same(t.id, id));
    const projectStillValid = projects.some((p) => same(p.id, value.projectId) && (!id || same(p.teamId, id)));
    onChange({
      departmentId: id && team ? String(team.departmentId ?? value.departmentId) : value.departmentId,
      teamId: id,
      projectId: projectStillValid ? value.projectId : "",
    });
  };

  const pickProject = (id) => {
    const project = projects.find((p) => same(p.id, id));
    onChange({
      departmentId: id && project ? String(project.departmentId ?? value.departmentId) : value.departmentId,
      teamId: id && project ? String(project.teamId ?? value.teamId) : value.teamId,
      projectId: id,
    });
  };

  return (
    <div className="mb-4 rounded-xl border border-white/10 bg-[#0f1a2e] p-3 sm:p-4" role="group" aria-label="Calendar filters">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-[1fr_1fr_1fr_auto] lg:items-end">
        <label className="block text-xs font-medium text-slate-400">
          Department
          <select className={`${selectClass} mt-1`} value={value.departmentId} onChange={(e) => pickDepartment(e.target.value)}>
            <option value="">All departments</option>
            {departments.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-xs font-medium text-slate-400">
          Team
          <select className={`${selectClass} mt-1`} value={value.teamId} onChange={(e) => pickTeam(e.target.value)}>
            <option value="">All teams</option>
            {teamOptions.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-xs font-medium text-slate-400">
          Project
          <select className={`${selectClass} mt-1`} value={value.projectId} onChange={(e) => pickProject(e.target.value)}>
            <option value="">All projects</option>
            {projectOptions.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </select>
        </label>
        <button
          type="button"
          onClick={() => onChange(NO_FILTERS)}
          disabled={!hasFilters(value)}
          className="rounded-lg bg-slate-800 px-4 py-2 text-sm font-medium text-slate-200 hover:bg-white/10 disabled:opacity-40"
        >
          Clear filters
        </button>
      </div>
      {loadError && <p className="mt-2 text-xs text-red-300">{loadError}</p>}
    </div>
  );
}
