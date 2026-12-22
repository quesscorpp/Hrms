variable "environment" {
  description = "Deployment environment"
  type        = string
}

variable "log_group_names" {
  description = "CloudWatch log group names"
  type        = list(string)
}

variable "retention_days" {
  description = "Number of days to retain logs"
  type        = number
  default     = 30
}

variable "tags" {
  description = "Common resource tags"
  type        = map(string)
  default     = {}
}
variable "db_instance_identifier" {
  description = "RDS database instance identifier for CloudWatch alarms"
  type        = string
}
variable "kms_key_arn" {
  description = "KMS key ARN for CloudWatch Logs encryption"
  type        = string
}

# H-5: CloudWatch Monitoring Configuration

variable "alb_arn_suffix" {
  description = "Application Load Balancer ARN suffix"
  type        = string
}

variable "ecs_cluster_name" {
  description = "HRMS ECS cluster name"
  type        = string
}

variable "ecs_service_names" {
  description = "HRMS ECS service names"
  type        = list(string)
}

variable "redis_cache_cluster_id" {
  description = "HRMS Redis cache cluster ID"
  type        = string
}

variable "alb_5xx_error_rate_threshold" {
  description = "ALB 5xx error rate threshold in percentage"
  type        = number
  default     = 2
}

variable "rds_cpu_threshold" {
  description = "RDS CPU utilization threshold"
  type        = number
  default     = 80
}

variable "ecs_cpu_threshold" {
  description = "ECS CPU utilization threshold"
  type        = number
  default     = 80
}

variable "ecs_memory_threshold" {
  description = "ECS memory utilization threshold"
  type        = number
  default     = 80
}

variable "redis_memory_threshold" {
  description = "Redis memory utilization threshold"
  type        = number
  default     = 75
}

variable "alarm_evaluation_periods" {
  description = "Number of consecutive periods for alarm evaluation"
  type        = number
  default     = 10
}

variable "alarm_period_seconds" {
  description = "CloudWatch alarm period in seconds"
  type        = number
  default     = 60
}

variable "redis_cache_node_id" {
  description = "HRMS Redis cache node ID for CloudWatch metrics"
  type        = string
}