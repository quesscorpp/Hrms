package com.hrms.backend.repository;

import com.hrms.backend.entity.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    Optional<Employee> findFirstByEmailIgnoreCase(String email);
    List<Employee> findByStatusIgnoreCase(String status);
    boolean existsByDepartmentIgnoreCase(String department);
    boolean existsByDesignationIgnoreCase(String designation);
    boolean existsByEmployeeCodeIgnoreCase(String employeeCode);

    @Query(value = "SELECT nextval('employee_code_seq')", nativeQuery = true)
    Long getNextEmployeeCodeSeq();
}