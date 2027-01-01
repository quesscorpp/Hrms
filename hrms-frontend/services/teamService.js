// HRMS-29 / HRMS-35: Teams, team members and projects (backend PR #144).
// All addresses live in services/endpoints.js.
//
//   GET    /api/v1/teams            HR / Super Admin see all, a Manager sees only own teams
//   POST   /api/v1/teams            { name, departmentId, leadEmployeeId, description }   (HR / Super Admin only)
//   PUT    /api/v1/teams/{id}       same fields                                           (HR / Super Admin only)
//   DELETE /api/v1/teams/{id}                                                             (HR / Super Admin only)
//   POST   /api/v1/teams/{id}/members            { employeeId }    409 if already a member
//   DELETE /api/v1/teams/{id}/members/{employeeId}
//   GET    /api/v1/projects         (optional ?teamId= and ?departmentId=)
//   POST   /api/v1/projects         { name, teamId }
//   DELETE /api/v1/projects/{id}
import { request } from "./api";
import { ENDPOINTS } from "./endpoints";
import { toList } from "./workflowService";

const query = (params = {}) => {
  const q = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== "") q.set(key, String(value));
  });
  const text = q.toString();
  return text ? `?${text}` : "";
};

const send = (url, method, body) =>
  request(url, { method, ...(body ? { body: JSON.stringify(body) } : {}) });

// ---------- teams ----------
// [{ id, name, description, departmentId, departmentName, leadEmployeeId, lead:{id,name},
//    members:[{id,name}], projects:[{id,name}] }]
export const getTeams = async (filters) => toList(await request(`${ENDPOINTS.teams}${query(filters)}`));
export const createTeam = (body) => send(ENDPOINTS.teams, "POST", body);
export const updateTeam = (id, body) => send(ENDPOINTS.team(id), "PUT", body);
export const deleteTeam = (id) => send(ENDPOINTS.team(id), "DELETE");

// ---------- members ----------
export const addTeamMember = (teamId, employeeId) =>
  send(ENDPOINTS.teamMembers(teamId), "POST", { employeeId: Number(employeeId) });
export const removeTeamMember = (teamId, employeeId) =>
  send(ENDPOINTS.teamMember(teamId, employeeId), "DELETE");

// ---------- projects ----------
// [{ id, name, code, description, status, teamId, teamName, departmentId, departmentName }]
export const getProjects = async (filters) => toList(await request(`${ENDPOINTS.projects}${query(filters)}`));
export const createProject = (body) => send(ENDPOINTS.projects, "POST", body);
export const deleteProject = (id) => send(ENDPOINTS.project(id), "DELETE");

// ---------- lists for the dropdowns ----------
export const getDepartmentList = async () =>
  toList(await request(ENDPOINTS.departments)).map((d) => ({ id: d.id, name: d.name }));

// HR only (employee list is large, the backend allows at most 200 per page)
export const getEmployeeOptions = async () => {
  const list = toList(await request(`${ENDPOINTS.employees}${query({ page: 0, size: 200 })}`));
  return list
    .map((e) => ({
      id: e.id,
      status: String(e.status || "ACTIVE").toUpperCase(),
      name:
        `${e.firstName || ""} ${e.lastName || ""}`.trim() || e.fullName || e.name || e.email || `Employee ${e.id}`,
      code: e.employeeCode || "",
    }))
    .filter((e) => e.id != null && e.status !== "INACTIVE");
};
