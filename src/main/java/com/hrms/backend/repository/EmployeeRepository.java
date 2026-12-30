package com.hrms.backend.repository;

import com.hrms.backend.entity.Employee;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    @EntityGraph(attributePaths = {"organization", "shift"})
    Optional<Employee> findFirstByEmailIgnoreCase(String email);

    @Override
    @EntityGraph(attributePaths = {"organization", "shift"})
    Optional<Employee> findById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Employee e WHERE e.id = :id")
    Optional<Employee> findByIdForUpdate(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"organization", "shift"})
    List<Employee> findAll();

    @EntityGraph(attributePaths = {"organization", "shift"})
    List<Employee> findByStatusIgnoreCase(String status);

    boolean existsByDepartmentIgnoreCase(String department);
    boolean existsByDesignationIgnoreCase(String designation);
    boolean existsByEmployeeCodeIgnoreCase(String employeeCode);

    @Query(value = "SELECT nextval('employee_code_seq')", nativeQuery = true)
    Long getNextEmployeeCodeSeq();
}