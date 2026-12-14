import { ENDPOINTS } from "../endpoints";
import api from "./api";

// GET http://localhost:8080/api/v1/employees
export const getEmployees = () => api.get(ENDPOINTS.employees);

// GET http://localhost:8080/api/v1/employees/{id}
export const getEmployeeById = (id) => api.get(`/employees/${id}`);

// PUT http://localhost:8080/api/v1/employees/{id}
export const updateEmployee = (id, data) => api.put(`/employees/${id}`, data);

// POST http://localhost:8080/api/v1/employees/{id}/deactivate  (HR Admin / Super Admin)
// Marks the employee INACTIVE and disables the linked login.
export const deactivateEmployee = (id) => api.post(`/employees/${id}/deactivate`);

// DELETE http://localhost:8080/api/v1/employees/{id}  (Super Admin only)
// 409 if the employee has attendance / leave / payroll history or direct reports.
export const deleteEmployee = (id) => api.delete(`/employees/${id}`);
