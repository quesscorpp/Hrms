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
  description = "count = only record what would be blocked. block = really block."
  type        = string
  default     = "count"

  validation {
    condition     = contains(["count", "block"], var.waf_mode)
    error_message = "waf_mode must be count or block."
  }
}

variable "login_path" {
  description = "Real login path, confirmed by Naresh."
  type        = string
  default     = "/api/v1/auth/login"
}

variable "payroll_path" {
  description = "Real payroll path prefix, confirmed by Naresh."
  type        = string
  default     = "/api/v1/payroll"
}

variable "login_rate_limit" {
  description = "Max login requests per visitor per 5 minutes. Praveen says about 25."
  type        = number
  default     = 25
}

variable "payroll_rate_limit" {
  description = "Max payroll requests per visitor per 5 minutes. Praveen says 300 to 500."
  type        = number
  default     = 400
}

variable "log_retention_days" {
  description = "How many days the WAF log is kept."
  type        = number
  default     = 30
}