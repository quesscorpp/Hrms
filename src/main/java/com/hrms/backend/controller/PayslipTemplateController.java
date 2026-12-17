package com.hrms.backend.controller;

import com.hrms.backend.dto.PayslipTemplateDto;
import com.hrms.backend.service.PayslipTemplateService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/payslip-templates")
@CrossOrigin(originPatterns = "*")
public class PayslipTemplateController {

    private final PayslipTemplateService templateService;

    public PayslipTemplateController(PayslipTemplateService templateService) {
        this.templateService = templateService;
    }

    @GetMapping("/default")
    public ResponseEntity<PayslipTemplateDto> getDefaultTemplate() {
        return ResponseEntity.ok(templateService.getDefaultTemplate());
    }

    @PutMapping("/default")
    public ResponseEntity<PayslipTemplateDto> updateDefaultTemplate(
            @RequestBody PayslipTemplateDto request,
            Authentication authentication) {
        assertAdminRole(authentication);
        return ResponseEntity.ok(templateService.saveDefaultTemplate(request));
    }

    private void assertAdminRole(Authentication auth) {
        boolean allowed = auth != null && auth.getAuthorities() != null
                && auth.getAuthorities().stream().anyMatch(a -> {
                    String role = a.getAuthority();
                    return "ROLE_SUPER_ADMIN".equals(role)
                            || "ROLE_HR_ADMIN".equals(role)
                            || "ROLE_FINANCE_ADMIN".equals(role);
                });
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only HR, Finance, and Super Admins can edit the payslip template");
        }
    }
}