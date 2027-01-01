"use client";

// HRMS-29  Teams & Projects tab on the Manager page.
//   - team cards: name, department, lead, description, member chips, project chips
//   - HR Admin / Super Admin: create / edit / delete a team, add or remove members and projects
//   - Manager: sees only their own teams (the server filters them), no edit buttons
import { useCallback, useEffect, useRef, useState } from "react";
import { Pencil, Plus, Trash2, Users, X } from "lucide-react";
import { useSession } from "@/services/features/utils/useSession.js";
import {
  addTeamMember,
  createProject,
  createTeam,
  deleteProject,
  deleteTeam,
  getDepartmentList,
  getEmployeeOptions,
  getTeams,
  removeTeamMember,
  updateTeam,
} from "@/services/teamService";

const EDIT_ROLES = ["HR_ADMIN", "SUPER_ADMIN"];
const EMPTY_FORM = { open: false, id: null, name: "", departmentId: "", leadEmployeeId: "", description: "" };

const inputClass =
  "w-full rounded-lg border border-white/10 bg-[#0f1a2e] px-3 py-2 text-sm text-slate-100 placeholder:text-slate-500 focus:border-sky-500 focus:outline-none";
const chipClass =
  "inline-flex items-center gap-1 rounded-full bg-white/10 px-2.5 py-1 text-xs font-medium text-slate-200";

export default function TeamsProjects() {
  const { role, ready } = useSession();
  const canEdit = EDIT_ROLES.includes(role);

  const [teams, setTeams] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [departments, setDepartments] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [form, setForm] = useState(EMPTY_FORM);
  const [memberPick, setMemberPick] = useState({}); // teamId -> employeeId chosen in the dropdown
  const [projectName, setProjectName] = useState({}); // teamId -> text typed in the project box
  const [busy, setBusy] = useState(false);
  const busyRef = useRef(false); // blocks a second click while the first request is running

  const loadTeams = useCallback(async () => {
    setLoading(true);
    try {
      setTeams(await getTeams());
      setError("");
    } catch (e) {
      setTeams([]);
      setError(e.message || "Could not load the teams.");
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    queueMicrotask(loadTeams);
  }, [loadTeams]);

  // dropdown data is needed only by people who can create / edit teams
  useEffect(() => {
    if (!ready || !canEdit) return undefined;
    let off = false;
    Promise.all([getDepartmentList(), getEmployeeOptions()])
      .then(([d, e]) => {
        if (off) return;
        setDepartments(d);
        setEmployees(e);
      })
      .catch((e) => !off && setError(e.message || "Could not load departments and employees."));
    return () => {
      off = true;
    };
  }, [ready, canEdit]);

  // runs one action: no double click, one error box, teams reloaded afterwards
  const run = async (action, successText) => {
    if (busyRef.current) return false;
    busyRef.current = true;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await action();
      await loadTeams();
      if (successText) setNotice(successText);
      return true;
    } catch (e) {
      setError(e.message || "Something went wrong. Please try again.");
      return false;
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  };

  const openCreate = () => setForm({ ...EMPTY_FORM, open: true });
  const openEdit = (t) =>
    setForm({
      open: true,
      id: t.id,
      name: t.name || "",
      departmentId: t.departmentId ? String(t.departmentId) : "",
      leadEmployeeId: t.leadEmployeeId ? String(t.leadEmployeeId) : "",
      description: t.description || "",
    });
  const closeForm = () => setForm(EMPTY_FORM);

  const submitForm = async (e) => {
    e.preventDefault();
    const name = form.name.trim();
    if (name.length < 2) return setError("Enter a team name of at least 2 characters.");
    if (!form.departmentId) return setError("Choose a department for the team.");
    const body = {
      name,
      departmentId: Number(form.departmentId),
      description: form.description.trim(),
      ...(form.leadEmployeeId ? { leadEmployeeId: Number(form.leadEmployeeId) } : {}),
    };
    const editing = form.id != null;
    const ok = await run(
      () => (editing ? updateTeam(form.id, body) : createTeam(body)),
      editing ? "Team updated." : "Team created."
    );
    if (ok) closeForm();
  };

  const removeTeam = (t) => {
    if (!window.confirm(`Delete the team "${t.name}"? Its members and projects are unlinked from it.`)) return;
    run(() => deleteTeam(t.id), "Team deleted.");
  };

  const addMember = async (t) => {
    const employeeId = memberPick[t.id];
    if (!employeeId) return setError("Choose an employee to add.");
    const ok = await run(() => addTeamMember(t.id, employeeId), "Member added.");
    if (ok) setMemberPick((m) => ({ ...m, [t.id]: "" }));
  };

  const addProject = async (t) => {
    const name = (projectName[t.id] || "").trim();
    if (name.length < 2) return setError("Enter a project name of at least 2 characters.");
    const ok = await run(() => createProject({ name, teamId: t.id }), "Project added.");
    if (ok) setProjectName((m) => ({ ...m, [t.id]: "" }));
  };

  const removeProject = (p) => {
    if (!window.confirm(`Delete the project "${p.name}"?`)) return;
    run(() => deleteProject(p.id), "Project deleted.");
  };

  return (
    <section aria-label="Teams and projects">
      <div className="mb-4 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <p className="text-sm text-slate-400">
          {canEdit
            ? "Create teams, choose a lead, and add members and projects."
            : "The teams you lead or belong to, with their members and projects."}
        </p>
        {canEdit && !form.open && (
          <button
            type="button"
            onClick={openCreate}
            className="inline-flex items-center justify-center gap-2 rounded-full bg-sky-500 px-4 py-2 text-sm font-medium text-white hover:bg-sky-400"
          >
            <Plus size={16} /> Create team
          </button>
        )}
      </div>

      {error && (
        <p role="alert" className="mb-4 rounded-xl border border-red-500/30 bg-red-500/10 px-4 py-2.5 text-sm text-red-300">
          {error}
        </p>
      )}
      {notice && !error && (
        <p role="status" className="mb-4 rounded-xl border border-green-500/30 bg-green-500/10 px-4 py-2.5 text-sm text-green-300">
          {notice}
        </p>
      )}

      {/* Create / edit team form (HR Admin and Super Admin only) */}
      {canEdit && form.open && (
        <form onSubmit={submitForm} className="mb-6 rounded-2xl border border-white/10 bg-[#111833] p-4 sm:p-6">
          <h2 className="mb-4 text-lg font-semibold text-slate-100">{form.id != null ? "Edit team" : "Create team"}</h2>
          <div className="grid gap-4 sm:grid-cols-2">
            <label className="block text-sm text-slate-300">
              Team name
              <input
                className={`${inputClass} mt-1`}
                value={form.name}
                maxLength={100}
                onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                placeholder="For example, Platform"
              />
            </label>
            <label className="block text-sm text-slate-300">
              Department
              <select
                className={`${inputClass} mt-1`}
                value={form.departmentId}
                onChange={(e) => setForm((f) => ({ ...f, departmentId: e.target.value }))}
              >
                <option value="">Choose a department</option>
                {departments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="block text-sm text-slate-300">
              Team lead
              <select
                className={`${inputClass} mt-1`}
                value={form.leadEmployeeId}
                onChange={(e) => setForm((f) => ({ ...f, leadEmployeeId: e.target.value }))}
              >
                <option value="">No lead yet</option>
                {employees.map((e) => (
                  <option key={e.id} value={e.id}>
                    {e.name}
                    {e.code ? ` (${e.code})` : ""}
                  </option>
                ))}
              </select>
              <span className="mt-1 block text-xs text-slate-500">
                A lead with the Manager role can open this tab and see the team.
              </span>
            </label>
            <label className="block text-sm text-slate-300">
              Description (optional)
              <input
                className={`${inputClass} mt-1`}
                value={form.description}
                maxLength={250}
                onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))}
                placeholder="What this team works on"
              />
            </label>
          </div>
          <div className="mt-4 flex gap-2">
            <button
              type="submit"
              disabled={busy}
              className="rounded-full bg-sky-500 px-5 py-2 text-sm font-medium text-white hover:bg-sky-400 disabled:opacity-60"
            >
              {busy ? "Saving..." : form.id != null ? "Save changes" : "Create team"}
            </button>
            <button
              type="button"
              onClick={closeForm}
              className="rounded-full bg-slate-800 px-5 py-2 text-sm font-medium text-slate-200 hover:bg-white/10"
            >
              Cancel
            </button>
          </div>
        </form>
      )}

      {loading && <p className="text-sm text-slate-400">Loading teams...</p>}

      {!loading && !error && teams.length === 0 && (
        <div className="rounded-2xl border border-dashed border-white/15 p-8 text-center">
          <Users className="mx-auto mb-2 text-slate-500" size={28} />
          <p className="text-sm text-slate-300">
            {canEdit ? "No teams yet. Click Create team to add the first one." : "You do not lead or belong to any team yet."}
          </p>
        </div>
      )}

      {/* Team cards */}
      <div className="grid gap-4 lg:grid-cols-2">
        {teams.map((t) => {
          const memberIds = new Set((t.members || []).map((m) => m.id));
          const choices = employees.filter((e) => !memberIds.has(e.id));
          return (
            <article key={t.id} className="rounded-2xl border border-white/10 bg-[#111833] p-4 sm:p-5">
              <header className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h3 className="truncate text-base font-semibold text-slate-100">{t.name}</h3>
                  <p className="mt-0.5 text-xs text-slate-400">{t.departmentName || "No department"}</p>
                </div>
                {canEdit && (
                  <div className="flex shrink-0 gap-1">
                    <button
                      type="button"
                      onClick={() => openEdit(t)}
                      aria-label={`Edit team ${t.name}`}
                      className="rounded-full p-2 text-slate-400 hover:bg-white/10 hover:text-white"
                    >
                      <Pencil size={16} />
                    </button>
                    <button
                      type="button"
                      onClick={() => removeTeam(t)}
                      disabled={busy}
                      aria-label={`Delete team ${t.name}`}
                      className="rounded-full p-2 text-slate-400 hover:bg-red-500/15 hover:text-red-300 disabled:opacity-50"
                    >
                      <Trash2 size={16} />
                    </button>
                  </div>
                )}
              </header>

              {t.description && <p className="mt-2 text-sm text-slate-300">{t.description}</p>}
              <p className="mt-3 text-sm text-slate-300">
                <span className="text-slate-500">Lead: </span>
                {t.lead?.name || "No lead yet"}
              </p>

              {/* members */}
              <div className="mt-4">
                <p className="mb-2 text-xs font-semibold text-slate-400">Members ({(t.members || []).length})</p>
                <ul className="flex flex-wrap gap-2">
                  {(t.members || []).map((m) => (
                    <li key={m.id} className={chipClass}>
                      {m.name}
                      {canEdit && (
                        <button
                          type="button"
                          disabled={busy}
                          aria-label={`Remove ${m.name} from ${t.name}`}
                          onClick={() => run(() => removeTeamMember(t.id, m.id), "Member removed.")}
                          className="rounded-full text-slate-400 hover:text-red-300 disabled:opacity-50"
                        >
                          <X size={12} />
                        </button>
                      )}
                    </li>
                  ))}
                  {(t.members || []).length === 0 && <li className="text-xs text-slate-500">No members yet.</li>}
                </ul>
                {canEdit && (
                  <div className="mt-2 flex gap-2">
                    <select
                      aria-label={`Add a member to ${t.name}`}
                      className={inputClass}
                      value={memberPick[t.id] || ""}
                      onChange={(e) => setMemberPick((m) => ({ ...m, [t.id]: e.target.value }))}
                    >
                      <option value="">Add a member</option>
                      {choices.map((e) => (
                        <option key={e.id} value={e.id}>
                          {e.name}
                          {e.code ? ` (${e.code})` : ""}
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => addMember(t)}
                      className="shrink-0 rounded-lg bg-sky-500/15 px-3 py-2 text-sm font-medium text-sky-300 hover:bg-sky-500/25 disabled:opacity-60"
                    >
                      Add
                    </button>
                  </div>
                )}
              </div>

              {/* projects */}
              <div className="mt-4">
                <p className="mb-2 text-xs font-semibold text-slate-400">Projects ({(t.projects || []).length})</p>
                <ul className="flex flex-wrap gap-2">
                  {(t.projects || []).map((p) => (
                    <li key={p.id} className={`${chipClass} bg-violet-500/15 text-violet-200`}>
                      {p.name}
                      {canEdit && (
                        <button
                          type="button"
                          disabled={busy}
                          aria-label={`Delete project ${p.name}`}
                          onClick={() => removeProject(p)}
                          className="rounded-full text-violet-300 hover:text-red-300 disabled:opacity-50"
                        >
                          <X size={12} />
                        </button>
                      )}
                    </li>
                  ))}
                  {(t.projects || []).length === 0 && <li className="text-xs text-slate-500">No projects yet.</li>}
                </ul>
                {canEdit && (
                  <div className="mt-2 flex gap-2">
                    <input
                      aria-label={`New project for ${t.name}`}
                      className={inputClass}
                      value={projectName[t.id] || ""}
                      maxLength={100}
                      placeholder="New project name"
                      onChange={(e) => setProjectName((m) => ({ ...m, [t.id]: e.target.value }))}
                    />
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => addProject(t)}
                      className="shrink-0 rounded-lg bg-violet-500/15 px-3 py-2 text-sm font-medium text-violet-200 hover:bg-violet-500/25 disabled:opacity-60"
                    >
                      Add
                    </button>
                  </div>
                )}
              </div>
            </article>
          );
        })}
      </div>
    </section>
  );
}
