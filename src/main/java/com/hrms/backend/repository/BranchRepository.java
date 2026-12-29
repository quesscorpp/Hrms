package com.hrms.backend.repository;

import com.hrms.backend.entity.Branch;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {

    @Override
    @EntityGraph(attributePaths = "organization")
    List<Branch> findAll();

    Optional<Branch> findFirstByNameIgnoreCaseAndOrganization_Id(String name, Long organizationId);
}