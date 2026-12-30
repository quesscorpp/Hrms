variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

variable "env" {
  type    = string
  default = "staging"
}

variable "deletion_protection" {
  type    = string
  default = "ACTIVE"

  validation {
    condition     = contains(["ACTIVE", "INACTIVE"], var.deletion_protection)
    error_message = "Use ACTIVE or INACTIVE."
  }
}

variable "callback_urls" {
  description = "Hosted-UI callback URLs, https only."
  type        = list(string)
  default     = []

  validation {
    condition     = alltrue([for u in var.callback_urls : startswith(u, "https://") || startswith(u, "http://localhost")])
    error_message = "Only https:// URLs (or http://localhost for tests)."
  }
}

variable "logout_urls" {
  description = "Hosted-UI sign-out URLs, https only."
  type        = list(string)
  default     = []

  validation {
    condition     = alltrue([for u in var.logout_urls : startswith(u, "https://") || startswith(u, "http://localhost")])
    error_message = "Only https:// URLs (or http://localhost for tests)."
  }
}
