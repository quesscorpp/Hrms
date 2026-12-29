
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

variable "https_tester_cidrs" {
  description = "HTTPS access CIDRs for approved staging testers"
  type        = list(string)

  validation {
    condition     = length(var.https_tester_cidrs) == 2 && alltrue([for cidr in var.https_tester_cidrs : can(cidrhost(cidr, 0))])
    error_message = "Exactly two valid HTTPS tester CIDRs must be provided."
  }
}
