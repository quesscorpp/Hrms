variable "name" {
  description = "Service and task family name, e.g. hrms-staging-api"
  type        = string
}

variable "container_name" {
  description = "Container name inside the task. null = same as name. The CD workflow (R-11) must use the same value."
  type        = string
  default     = null
}

variable "cluster_arn" {
  description = "ARN of the ECS cluster (hrms-staging)"
  type        = string
}

variable "image" {
  description = "Full image URI with tag, e.g. 056816919054.dkr.ecr.ap-south-1.amazonaws.com/hrms-api:abc1234"
  type        = string
}

variable "cpu" {
  description = "Fargate CPU units (256, 512, 1024 ...)"
  type        = number
}

variable "memory" {
  description = "Fargate memory in MB. Must be a valid pair with cpu."
  type        = number
}

variable "container_port" {
  description = "Port the container listens on. null = no port (worker)."
  type        = number
  default     = null
}

variable "execution_role_arn" {
  description = "Role ECS uses to pull the image, read secrets, write logs"
  type        = string
}

variable "task_role_arn" {
  description = "Role the application code runs as (S3 access etc.)"
  type        = string
}

variable "subnet_ids" {
  description = "Private app subnets for the tasks"
  type        = list(string)
}

variable "security_group_ids" {
  description = "Security groups for the tasks (sg-ecs-app from Julius)"
  type        = list(string)
}

variable "desired_count" {
  description = "Number of tasks. 0 = service exists but runs nothing."
  type        = number
  default     = 0
}

variable "environment" {
  description = "Plain (non-secret) environment variables"
  type        = map(string)
  default     = {}
}

variable "secrets" {
  description = "Env var name => Secrets Manager secret ARN. Only ARNs here, never values."
  type        = map(string)
  default     = {}
}

variable "log_group_name" {
  description = "Existing CloudWatch log group, e.g. /ecs/hrms-api (created by Hemant)"
  type        = string
}

variable "aws_region" {
  description = "Region for the awslogs driver"
  type        = string
  default     = "ap-south-1"
}

variable "cpu_architecture" {
  description = "X86_64 or ARM64. Must match how the image was built."
  type        = string
  default     = "X86_64"
}

variable "target_group_arn" {
  description = "ALB target group ARN. null = not behind the ALB yet."
  type        = string
  default     = null
}

variable "stop_timeout" {
  description = "Seconds ECS waits after SIGTERM before killing the container. The API shuts down gracefully for up to 30 s."
  type        = number
  default     = 40
}

variable "health_check_grace_period_seconds" {
  description = "Only used when target_group_arn is set. Spring Boot takes 1-2 minutes to start."
  type        = number
  default     = 120
}

variable "tags" {
  type    = map(string)
  default = {}
}

variable "capacity_provider_strategy" {
  description = "Capacity providers for the service, e.g. FARGATE and FARGATE_SPOT. Empty = plain launch_type FARGATE."
  type = list(object({
    capacity_provider = string
    weight            = number
    base              = optional(number, 0)
  }))
  default = []
}