package com.hrms.backend.repository;

import com.hrms.backend.entity.Asset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AssetRepository extends JpaRepository<Asset, Long> {
    Optional<Asset> findByAssetTagIgnoreCase(String assetTag);
    boolean existsByAssetTagIgnoreCase(String assetTag);
    List<Asset> findByAssignedEmployeeIdOrderByUpdatedAtDesc(Long employeeId);
    List<Asset> findByStatusIgnoreCaseOrderByUpdatedAtDesc(String status);
    List<Asset> findAllByOrderByUpdatedAtDesc();
    long countByAssignedEmployeeIdAndStatusIgnoreCase(Long employeeId, String status);
}