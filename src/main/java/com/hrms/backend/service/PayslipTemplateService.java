package com.hrms.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hrms.backend.dto.PayslipFieldDto;
import com.hrms.backend.dto.PayslipTemplateDto;
import com.hrms.backend.entity.PayslipTemplate;
import com.hrms.backend.repository.PayslipTemplateRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class PayslipTemplateService {

    private static final String DEFAULT_KEY = "default";

    private static final Set<String> ALLOWED_KEYS = Set.of(
            "logo", "companyName", "payslipTitle", "employeeName", "employeeId",
            "designation", "bankDetails", "earnings", "deductions", "netPay", "signature"
    );

    private final PayslipTemplateRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PayslipTemplateService(PayslipTemplateRepository repository) {
        this.repository = repository;
    }

    public PayslipTemplateDto getDefaultTemplate() {
        return repository.findByTemplateKey(DEFAULT_KEY)
                .map(this::deserializeAndMerge)
                .orElseGet(() -> new PayslipTemplateDto(defaultFields()));
    }

    @Transactional
    public PayslipTemplateDto saveDefaultTemplate(PayslipTemplateDto request) {
        if (request == null || request.getFields() == null || request.getFields().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Template fields cannot be empty");
        }

        Map<String, PayslipFieldDto> validatedByKey = new LinkedHashMap<>();
        for (PayslipFieldDto field : request.getFields()) {
            if (field == null || field.getKey() == null || !ALLOWED_KEYS.contains(field.getKey())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Unsupported payslip field key: " + (field != null ? field.getKey() : "null"));
            }
            if (field.getX() == null || field.getY() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Missing x/y coordinates for field: " + field.getKey());
            }
            if (field.getX() < 0.0 || field.getX() > 100.0 || field.getY() < 0.0 || field.getY() > 100.0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Coordinates for " + field.getKey() + " must be between 0 and 100");
            }

            double roundedX = Math.round(field.getX() * 10.0) / 10.0;
            double roundedY = Math.round(field.getY() * 10.0) / 10.0;
            boolean visible = field.getVisible() == null || field.getVisible();
            validatedByKey.put(field.getKey(), new PayslipFieldDto(field.getKey(), roundedX, roundedY, visible));
        }

        List<PayslipFieldDto> merged = mergeWithDefaults(new ArrayList<>(validatedByKey.values()));

        PayslipTemplate entity = repository.findByTemplateKey(DEFAULT_KEY)
                .orElseGet(() -> {
                    PayslipTemplate t = new PayslipTemplate();
                    t.setTemplateKey(DEFAULT_KEY);
                    return t;
                });

        try {
            entity.setLayoutJson(objectMapper.writeValueAsString(merged));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save template", e);
        }

        repository.save(entity);
        return new PayslipTemplateDto(merged);
    }

    private PayslipTemplateDto deserializeAndMerge(PayslipTemplate entity) {
        try {
            List<PayslipFieldDto> saved = objectMapper.readValue(
                    entity.getLayoutJson(),
                    new TypeReference<List<PayslipFieldDto>>() {}
            );
            return new PayslipTemplateDto(mergeWithDefaults(saved));
        } catch (Exception e) {
            return new PayslipTemplateDto(defaultFields());
        }
    }

    private List<PayslipFieldDto> mergeWithDefaults(List<PayslipFieldDto> saved) {
        Map<String, PayslipFieldDto> byKey = new HashMap<>();
        if (saved != null) {
            for (PayslipFieldDto f : saved) {
                if (f != null && f.getKey() != null) {
                    byKey.put(f.getKey(), f);
                }
            }
        }
        List<PayslipFieldDto> result = new ArrayList<>();
        for (PayslipFieldDto def : defaultFields()) {
            PayslipFieldDto custom = byKey.get(def.getKey());
            if (custom != null) {
                result.add(new PayslipFieldDto(
                        def.getKey(),
                        custom.getX() != null ? custom.getX() : def.getX(),
                        custom.getY() != null ? custom.getY() : def.getY(),
                        custom.getVisible() == null || custom.getVisible()
                ));
            } else {
                result.add(def);
            }
        }
        return result;
    }

    public static List<PayslipFieldDto> defaultFields() {
        return List.of(
                new PayslipFieldDto("logo", 6.0, 4.0, true),
                new PayslipFieldDto("companyName", 32.0, 5.0, true),
                new PayslipFieldDto("payslipTitle", 32.0, 12.0, true),
                new PayslipFieldDto("employeeName", 6.0, 22.0, true),
                new PayslipFieldDto("employeeId", 54.0, 22.0, true),
                new PayslipFieldDto("designation", 6.0, 28.0, true),
                new PayslipFieldDto("bankDetails", 54.0, 28.0, true),
                new PayslipFieldDto("earnings", 6.0, 40.0, true),
                new PayslipFieldDto("deductions", 52.0, 40.0, true),
                new PayslipFieldDto("netPay", 6.0, 66.0, true),
                new PayslipFieldDto("signature", 62.0, 84.0, true)
        );
    }
}