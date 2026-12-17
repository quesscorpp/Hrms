package com.hrms.backend.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class PayslipFieldDto {

    private String key;
    private Double x;
    private Double y;
    private Boolean visible;

    public PayslipFieldDto() {}

    public PayslipFieldDto(String key, Double x, Double y, Boolean visible) {
        this.key = key;
        this.x = x;
        this.y = y;
        this.visible = visible;
    }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public Double getX() { return x; }
    public void setX(Double x) { this.x = x; }

    public Double getY() { return y; }
    public void setY(Double y) { this.y = y; }

    public Boolean getVisible() { return visible; }
    public void setVisible(Boolean visible) { this.visible = visible; }
}