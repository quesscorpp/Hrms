
variable "vpc_cidr" {
  description = "CIDR block for HRMS VPC"
  type        = string
  default     = "10.0.0.0/16"
}

variable "environment" {
  description = "Deployment environment"
  type        = string
}

variable "flow_logs_log_group_arn" {
  description = "CloudWatch Log Group ARN for VPC Flow Logs"
  type        = string
}

variable "single_nat" {
  description = "Create only one NAT Gateway in test mode"
  type        = bool
  default     = true
}

# J-8: ALB access allowlist - temporarily allow all IPv4
variable "alb_tester_ips" {
  description = "ALB access allowed from all IPv4 addresses temporarily"
  type        = list(string)
  default     = ["0.0.0.0/0"]

  validation {
    condition = alltrue([
      for ip in var.alb_tester_ips :
      can(cidrhost(ip, 0))
    ])
    error_message = "Each ALB access CIDR must be valid."
  }
}
