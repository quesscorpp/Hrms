# HRMS RDS Module Variables

# Database identifier
variable "db_identifier" {
  description = "RDS database identifier"
  type        = string
}

# Database name
variable "db_name" {
  description = "HRMS database name"
  type        = string
}

# Database master username
variable "db_username" {
  description = "Database master username"
  type        = string
}

# RDS instance class
variable "db_instance_class" {
  description = "RDS instance class"
  type        = string
}

# RDS Availability Zone
variable "db_availability_zone" {
  description = "Availability Zone for HRMS PostgreSQL"
  type        = string
  default     = "ap-south-1a"
}

# RDS subnet group
variable "db_subnet_group_name" {
  description = "Private database subnet group"
  type        = string
}

# RDS security groups
variable "vpc_security_group_ids" {
  description = "Database security group IDs"
  type        = list(string)
}

# Deployment environment
variable "environment" {
  description = "Deployment environment"
  type        = string
  default     = "staging"

  validation {
    condition = contains(
      ["dev", "staging", "production"],
      var.environment
    )

    error_message = "Environment must be dev, staging, or production."
  }
}
# RDS customer-managed KMS key
variable "kms_key_id" {
  description = "Customer-managed KMS key ARN for RDS storage encryption"
  type        = string
}
# Enable Multi-AZ in production
variable "multi_az" {
  description = "Enable Multi-AZ deployment for production"
  type        = bool
  default     = false
}

# Enable deletion protection in production
variable "deletion_protection" {
  description = "Protect the database from accidental deletion"
  type        = bool
  default     = false
}

# Final snapshot identifier used when destroying the database
variable "final_snapshot_identifier" {
  description = "Identifier for the final RDS snapshot"
  type        = string
}

# Optional snapshot ID for restoring a test database
variable "snapshot_id" {
  description = "Optional RDS snapshot identifier to restore from"
  type        = string
  default     = null
}
variable "engine_version" {
  description = "PostgreSQL engine version for HRMS RDS"
  type        = string
}

variable "parameter_group_family" {
  description = "PostgreSQL parameter group family matching the selected engine major version"
  type        = string
}