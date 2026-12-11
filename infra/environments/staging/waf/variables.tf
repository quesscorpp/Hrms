variable "aws_region" {
  description = "WAF for CloudFront must live in us-east-1. Do not change this."
  type        = string
  default     = "us-east-1"
}

variable "env" {
  description = "Environment name used in resource names and tags."
  type        = string
  default     = "staging"
}

variable "waf_mode" {
  description = "count = only record what would be blocked (safe start). block = really block."
  type        = string
  default     = "count"

  validation {
    condition     = contains(["count", "block"], var.waf_mode)
    error_message = "waf_mode must be count or block."
  }
}

variable "login_rate_limit" {
  description = "Most requests one visitor may send to /login in 5 minutes. Value to be agreed with the PM."
  type        = number
  default     = 100
}

variable "payroll_rate_limit" {
  description = "Most requests one visitor may send to /api/payroll in 5 minutes. Value to be agreed with the PM."
  type        = number
  default     = 100
}

variable "log_retention_days" {
  description = "How many days the WAF log is kept."
  type        = number
  default     = 30
}
