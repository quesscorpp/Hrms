package com.hrms.backend.repository;

import com.hrms.backend.entity.Branch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {
    Optional<Branch> findFirstByNameIgnoreCaseAndOrganization_Id(String name, Long organizationId);
}