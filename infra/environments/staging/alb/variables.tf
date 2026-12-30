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

# ---- New switches, all OFF by default (15 Dec) ----
variable "alb_log_bucket" {
  description = "S3 bucket for ALB access logs (SSE-S3, created by Hemant). Empty = logs off."
  type        = string
  default     = ""
}

variable "origin_header_name" {
  description = "Header that CloudFront adds to every request to the ALB."
  type        = string
  default     = "X-Origin-Verify"
}

variable "origin_header_secret_name" {
  description = "Secrets Manager secret (JSON key header_value) with the header value. Written by Julius; Terraform reads it, nobody reads it by hand."
  type        = string
  default     = "hrms/staging/cloudfront/alb-origin-header"
}

variable "enable_origin_header_rules" {
  description = "Add the header-checked rules (priority 5 api, 20 web) next to the open rule. Only after CloudFront exists and Julius has written the header value."
  type        = bool
  default     = false
}

variable "lock_down_alb" {
  description = "LAST step: default action becomes a fixed 403 and the open /api/* rule is removed. Only after CloudFront is tested end to end."
  type        = bool
  default     = false
}

variable "enable_https" {
  description = "Fallback (no CloudFront): add the port 443 listener. Needs certificate_arn and port 443 on the ALB security group (Julius)."
  type        = bool
  default     = false
}

variable "certificate_arn" {
  description = "ACM certificate ARN in ap-south-1 for the HTTPS listener."
  type        = string
  default     = ""
}

variable "redirect_http_to_https" {
  description = "Redirect port 80 to 443. Only after the HTTPS listener works."
  type        = bool
  default     = false
}