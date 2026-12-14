package com.hrms.backend.service;

import com.hrms.backend.entity.AuditLog;
import com.hrms.backend.entity.DataRetentionPolicy;
import com.hrms.backend.repository.AuditLogRepository;
import com.hrms.backend.repository.DataRetentionPolicyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DpdpComplianceService {

    private final DataRetentionPolicyRepository policyRepository;
    private final AuditLogRepository auditLogRepository;

    @Value("${app.storage.type:local}")
    private String storageType;

    @Value("${aws.s3.bucket-name:local-test-bucket}")
    private String bucketName;

    @Value("${aws.region:ap-south-1}")
    private String awsRegion;

    public DpdpComplianceService(DataRetentionPolicyRepository policyRepository,
                                 AuditLogRepository auditLogRepository) {
        this.policyRepository = policyRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public DataRetentionPolicy upsertPolicy(Long organizationId,
                                            String dataCategory,
                                            String s3Prefix,
                                            Integer retentionDays,
                                            Boolean autoPurgeEnabled,
                                            String actor) {
        if (organizationId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "organizationId is required");
        }
        if (dataCategory == null || dataCategory.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dataCategory is required");
        }
        if (retentionDays == null || retentionDays < 30) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "retentionDays must be at least 30 days");
        }

        String normalizedCategory = dataCategory.trim().toUpperCase(Locale.ROOT);
        String resolvedPrefix = (s3Prefix == null || s3Prefix.isBlank())
                ? normalizedCategory.toLowerCase(Locale.ROOT) + "/"
                : (s3Prefix.trim().endsWith("/") ? s3Prefix.trim() : s3Prefix.trim() + "/");

        DataRetentionPolicy policy = policyRepository
                .findByOrganizationIdAndDataCategoryIgnoreCase(organizationId, normalizedCategory)
                .orElseGet(DataRetentionPolicy::new);

        policy.setOrganizationId(organizationId);
        policy.setDataCategory(normalizedCategory);
        policy.setS3Prefix(resolvedPrefix);
        policy.setRetentionDays(retentionDays);
        policy.setAutoPurgeEnabled(autoPurgeEnabled != null ? autoPurgeEnabled : Boolean.TRUE);
        policy.setUpdatedBy(resolveActor(actor));
        policy.setUpdatedAt(LocalDateTime.now());

        DataRetentionPolicy saved = policyRepository.save(policy);
        auditLogRepository.save(new AuditLog(
                "DPDP_RETENTION_POLICY_UPDATED", "DataRetentionPolicy", saved.getId(), resolveActor(actor),
                "Updated retention policy org=" + organizationId + " category=" + normalizedCategory
                        + " prefix=" + resolvedPrefix + " days=" + retentionDays));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<DataRetentionPolicy> listPolicies(Long organizationId) {
        return policyRepository.findByOrganizationIdOrderByDataCategoryAsc(organizationId);
    }

    @Transactional
    public Map<String, Object> applyS3LifecyclePolicies(Long organizationId, String actor) {
        List<DataRetentionPolicy> policies = policyRepository.findByOrganizationIdOrderByDataCategoryAsc(organizationId);
        List<LifecycleRule> rules = new ArrayList<>();

        for (DataRetentionPolicy p : policies) {
            if (!Boolean.TRUE.equals(p.getAutoPurgeEnabled())) continue;
            LifecycleRule rule = LifecycleRule.builder()
                    .id("dpdp-org-" + organizationId + "-" + p.getDataCategory().toLowerCase(Locale.ROOT))
                    .status(ExpirationStatus.ENABLED)
                    .filter(LifecycleRuleFilter.builder().prefix(p.getS3Prefix()).build())
                    .expiration(LifecycleExpiration.builder().days(p.getRetentionDays()).build())
                    .build();
            rules.add(rule);
            p.setLastAppliedAt(LocalDateTime.now());
            policyRepository.save(p);
        }

        boolean appliedToAws = false;
        if (!"local".equalsIgnoreCase(storageType) && !rules.isEmpty()) {
            try (S3Client s3 = S3Client.builder()
                    .region(Region.of(awsRegion))
                    .credentialsProvider(DefaultCredentialsProvider.create())
                    .build()) {
                PutBucketLifecycleConfigurationRequest req = PutBucketLifecycleConfigurationRequest.builder()
                        .bucket(bucketName)
                        .lifecycleConfiguration(BucketLifecycleConfiguration.builder().rules(rules).build())
                        .build();
                s3.putBucketLifecycleConfiguration(req);
                appliedToAws = true;
            }
        }

        auditLogRepository.save(new AuditLog(
                "DPDP_S3_LIFECYCLE_APPLIED", "DataRetentionPolicy", organizationId, resolveActor(actor),
                "Applied " + rules.size() + " S3 lifecycle rule(s) (awsApplied=" + appliedToAws + ", bucket=" + bucketName + ")"));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("organizationId", organizationId);
        res.put("bucketName", bucketName);
        res.put("storageType", storageType);
        res.put("appliedToAws", appliedToAws);
        res.put("rulesCount", rules.size());
        return res;
    }

    private String resolveActor(String actor) {
        return (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
    }
}