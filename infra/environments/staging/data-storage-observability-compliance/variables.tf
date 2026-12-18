# AWS Configuration

variable "aws_region" {
  description = "AWS deployment region"
  type        = string
}

# Environment Configuration

variable "environment" {
  description = "HRMS deployment environment"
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

# RDS PostgreSQL Configuration

variable "db_identifier" {
  description = "HRMS RDS identifier"
  type        = string
}

variable "db_name" {
  description = "HRMS PostgreSQL database name"
  type        = string
}

variable "db_username" {
  description = "Database master username"
  type        = string
}

variable "db_instance_class" {
  description = "RDS instance class"
  type        = string
}

variable "db_subnet_ids" {
  description = "Private subnet IDs for HRMS RDS and Redis"
  type        = list(string)

  validation {
    condition     = length(var.db_subnet_ids) >= 2
    error_message = "At least two private subnet IDs in different Availability Zones are required."
  }
}

# Redis Configuration

variable "redis_name" {
  description = "HRMS Redis replication group name"
  type        = string
}

variable "redis_node_type" {
  description = "Approved ElastiCache node type"
  type        = string
}

variable "redis_engine_version" {
  description = "Approved Redis OSS engine version"
  type        = string
}

# CloudWatch Configuration

variable "cloudwatch_log_group_names" {
  description = "CloudWatch log group names for HRMS services"
  type        = list(string)

  default = [
    "/ecs/hrms-staging-api",
    "/ecs/hrms-staging-web",
    "/ecs/hrms-staging-worker",
    "/aws/vpc/hrms-staging-flow-logs"
  ]
}
variable "cloudwatch_logs_kms_key_arn" {
  description = "KMS key ARN for HRMS CloudWatch Logs"
  type        = string
}
variable "final_snapshot_identifier" {
  description = "Unique identifier for the final RDS snapshot"
  type        = string
}

variable "snapshot_id" {
  description = "Optional snapshot ID for restoring RDS"
  type        = string
  default     = null
}
variable "redis_auth_token" {
  description = "Ephemeral Redis AUTH token retrieved securely from Secrets Manager"
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "redis_auth_token_version" {
  description = "Redis AUTH token version"
  type        = number
  default     = 1
}
variable "db_engine_version" {
  description = "PostgreSQL engine version"
  type        = string
}

variable "db_parameter_group_family" {
  description = "PostgreSQL parameter group family"
  type        = string
}
variable "static_bucket_name" {
  description = "Unique S3 bucket name for HRMS static assets"
  type        = string
}

variable "logs_bucket_name" {
  description = "Unique S3 bucket name for HRMS logs"
  type        = string
}