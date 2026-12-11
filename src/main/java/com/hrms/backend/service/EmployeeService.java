package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.Employee;
import java.util.List;
import java.util.Optional;

public interface EmployeeService {
    Employee saveEmployee(Employee employee);
    List<Employee> getAllEmployees();
    List<Employee> searchEmployees(String department, String status, String search);
    Optional<Employee> getEmployeeById(Long id);
    Optional<Employee> getEmployeeByEmail(String email);
    Employee updateEmployee(Long id, Employee updates);
    Employee updateSelfProfile(String email, Employee updates);
    void deleteEmployee(Long id, String actorEmail);
    Employee deactivateEmployee(Long id, String actorEmail);
    List<AuditLog> getEmployeeAuditLogs(Long employeeId);
}