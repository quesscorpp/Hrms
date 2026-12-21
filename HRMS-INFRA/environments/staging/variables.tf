variable "edge_mode" {
  description = "Deployment mode: alb or cloudfront"
  type        = string
  default     = "alb"

  validation {
    condition     = contains(["alb", "cloudfront"], var.edge_mode)
    error_message = "edge_mode must be either alb or cloudfront."
  }
}