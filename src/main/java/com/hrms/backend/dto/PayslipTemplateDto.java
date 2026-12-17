package com.hrms.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class PayslipTemplateDto {

    private List<PayslipFieldDto> fields;

    public PayslipTemplateDto() {}

    public PayslipTemplateDto(List<PayslipFieldDto> fields) {
        this.fields = fields;
    }

    public List<PayslipFieldDto> getFields() { return fields; }
    public void setFields(List<PayslipFieldDto> fields) { this.fields = fields; }
}