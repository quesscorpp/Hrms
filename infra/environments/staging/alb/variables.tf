variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

# Set in plan.tfvars (local file, never committed)
variable "vpc_id" {
  description = "VPC for the target groups"
  type        = string
}

variable "public_subnet_ids" {
  description = "Public subnets (a, b, c) for the load balancer"
  type        = list(string)
}

variable "alb_security_group_id" {
  description = "ALB security group from Julius (hrms-staging-sg-alb-public). Do not create a second one."
  type        = string
}

variable "api_port" {
  type    = number
  default = 8080
}

variable "web_port" {
  type    = number
  default = 3000
}

variable "health_check_path" {
  description = "Both containers answer /health without login"
  type        = string
  default     = "/health"
}
