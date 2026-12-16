variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

# Set in plan.tfvars (local file, never committed)
variable "private_subnet_ids" {
  description = "Private app subnets for the ECS tasks"
  type        = list(string)
}

variable "ecs_security_group_id" {
  description = "ECS security group from Julius (hrms-staging-sg-ecs-app)"
  type        = string
}

variable "docs_bucket" {
  description = "The one bucket the app uses (AWS_S3_BUCKET_NAME). Confirmed by Naresh."
  type        = string
  default     = "quesscorp-hrms-docs-staging-056816919054"
}

# Placeholders until the ALB exists (R-06). A later apply creates a new task definition revision.
variable "api_url" {
  type    = string
  default = "http://hrms-staging-alb-2144611442.ap-south-1.elb.amazonaws.com"
}

variable "web_url" {
  type    = string
  default = "http://hrms-staging-alb-2144611442.ap-south-1.elb.amazonaws.com"
}

# Never used for a real deploy. The deploy pipeline pushes the commit SHA.
variable "image_tag" {
  type    = string
  default = "bootstrap"
}

variable "log_group_api" {
  type    = string
  default = "/ecs/hrms-staging-api"
}

variable "log_group_web" {
  type    = string
  default = "/ecs/hrms-staging-web"
}

variable "log_group_worker" {
  type    = string
  default = "/ecs/hrms-staging-worker"
}

variable "api_cpu" {
  type    = number
  default = 512
}

variable "api_memory" {
  type    = number
  default = 1024
}

variable "web_cpu" {
  type    = number
  default = 256
}

variable "web_memory" {
  type    = number
  default = 512
}

variable "worker_cpu" {
  type    = number
  default = 512
}

variable "worker_memory" {
  type    = number
  default = 1024
}

# 0 = the service exists but runs nothing. Raise only when DB, Redis, log groups and buckets exist.
variable "api_desired_count" {
  type    = number
  default = 0
}

variable "web_desired_count" {
  type    = number
  default = 0
}

variable "worker_desired_count" {
  type    = number
  default = 0
}


variable "ses_sender_email" {
  description = "Verified SES sender (AWS_SES_SENDER_EMAIL)."
  type        = string
  default     = "rahul.dev@qmail.quesscorp.com"
}

variable "otp_email_mode" {
  description = "How OTP email is sent. ses = AWS SES only."
  type        = string
  default     = "ses"
}

variable "api_task_role_arn" {
  description = "Task role for the api service. Empty = use the shared task role from ecs-base (Julius J-6 creates the per-service roles)."
  type        = string
  default     = ""
}

variable "web_task_role_arn" {
  description = "Task role for the web service. Empty = use the shared task role from ecs-base (Julius J-6 creates the per-service roles)."
  type        = string
  default     = ""
}

variable "worker_task_role_arn" {
  description = "Task role for the worker service. Empty = use the shared task role from ecs-base (Julius J-6 creates the per-service roles)."
  type        = string
  default     = ""
}
