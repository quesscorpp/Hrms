variable "edge_mode" {
  description = "Deployment mode: alb or cloudfront"
  type        = string
  default     = "alb"

  validation {
    condition     = contains(["alb", "cloudfront"], var.edge_mode)
    error_message = "edge_mode must be either alb or cloudfront."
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
