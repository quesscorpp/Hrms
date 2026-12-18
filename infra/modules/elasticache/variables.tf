#HRMS ElastiCache Module Variables

variable "name" {
  description = "Name of the HRMS Redis replication group"
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{0,39}$", var.name))
    error_message = "Name must start with a lowercase letter and contain only lowercase letters, numbers, and hyphens (maximum 40 characters)."
  }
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

variable "subnet_ids" {
  description = "Private subnet IDs from the HRMS VPC"
  type        = list(string)

  validation {
    condition     = length(var.subnet_ids) >= 2
    error_message = "At least two private subnet IDs are required."
  }
}

variable "security_group_ids" {
  description = "Redis security group IDs created for HRMS"
  type        = list(string)

  validation {
    condition     = length(var.security_group_ids) >= 1
    error_message = "At least one Redis security group ID must be provided."
  }
}

variable "node_type" {
  description = "ElastiCache node instance type"
  type        = string
}

variable "engine_version" {
  description = "Redis OSS engine version"
  type        = string
}

variable "parameter_group_name" {
  description = "Redis parameter group"
  type        = string
  default     = "default.redis7"
}

variable "num_node_groups" {
  description = "Number of Redis shards"
  type        = number
  default     = 1

  validation {
    condition     = var.num_node_groups >= 1
    error_message = "At least one Redis shard is required."
  }
}

variable "replicas_per_node_group" {
  description = "Number of replicas per Redis shard"
  type        = number
  default     = 0

  validation {
    condition     = var.replicas_per_node_group >= 0 && var.replicas_per_node_group <= 5
    error_message = "Replicas per shard must be between 0 and 5."
  }
}

variable "port" {
  description = "Redis service port"
  type        = number
  default     = 6379
}

variable "snapshot_retention_limit" {
  description = "Number of days to retain automatic backups"
  type        = number
  default     = 1

  validation {
    condition     = var.snapshot_retention_limit >= 0 && var.snapshot_retention_limit <= 35
    error_message = "Snapshot retention must be between 0 and 35 days."
  }
}

variable "snapshot_window" {
  description = "Preferred daily backup window in UTC"
  type        = string
  default     = null
}

variable "maintenance_window" {
  description = "Preferred weekly maintenance window"
  type        = string
  default     = null
}

variable "kms_key_id" {
  description = "Optional customer-managed KMS key for encryption at rest"
  type        = string
  default     = null
}

variable "tags" {
  description = "Additional resource tags"
  type        = map(string)
  default     = {}
}

variable "automatic_failover_enabled" {
  description = "Enable automatic failover for production Redis"
  type        = bool
  default     = false
}

variable "multi_az_enabled" {
  description = "Enable Multi-AZ for production Redis"
  type        = bool
  default     = false
}
variable "auth_token_wo" {
  description = "Redis AUTH token supplied securely at runtime"
  type        = string
  sensitive   = true
  ephemeral   = true
  default     = null
}

variable "auth_token_wo_version" {
  description = "Version number used to trigger Redis AUTH token updates"
  type        = number
  default     = 1
}