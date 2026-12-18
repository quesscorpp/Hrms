variable "environment" {
  description = "HRMS environment"
  type        = string
}

variable "rds_arn" {
  description = "ARN of the HRMS PostgreSQL RDS instance to back up"
  type        = string
}

variable "rds_kms_key_arn" {
  description = "Customer-managed KMS key ARN used by the HRMS RDS instance"
  type        = string
}