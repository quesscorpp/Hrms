# HRMS S3 Module Variables

variable "documents_bucket_name" {
  description = "S3 bucket for HRMS employee documents"
  type        = string
}

variable "payslips_bucket_name" {
  description = "S3 bucket for HRMS payslips"
  type        = string
}

variable "tags" {
  description = "Common tags for S3 resources"
  type        = map(string)
  default     = {}
}

variable "environment" {
  description = "Deployment environment"
  type        = string
  default     = "staging"

  validation {
    condition     = contains(["dev", "staging", "production"], var.environment)
    error_message = "Environment must be dev, staging, or production."
  }
}
# Customer-managed KMS key for HRMS S3 buckets
variable "kms_key_arn" {
  description = "Customer-managed KMS key ARN for S3 encryption"
  type        = string
}
variable "static_bucket_name" {
  description = "S3 bucket for HRMS static assets"
  type        = string
}

variable "logs_bucket_name" {
  description = "S3 bucket for HRMS logs"
  type        = string
}