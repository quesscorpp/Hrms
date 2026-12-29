
variable "environment" {
  description = "Environment name"
  type        = string
}

variable "alb_domain_name" {
  description = "ALB DNS name"
  type        = string
}

variable "alb_origin_id" {
  description = "CloudFront ALB origin identifier"
  type        = string
  default     = "hrms-alb-origin"
}

variable "alb_custom_header_name" {
  description = "Optional secret header name sent to ALB"
  type        = string
  sensitive   = true
  default     = null
}

variable "alb_custom_header_value" {
  description = "Optional secret header value sent to ALB"
  type        = string
  sensitive   = true
  default     = null
}

variable "s3_bucket_name" {
  description = "Existing private S3 static bucket"
  type        = string
}

variable "waf_web_acl_arn" {
  description = "Existing CloudFront WAF ARN"
  type        = string
}

variable "s3_origin_access_control_id" {
  description = "Existing S3 Origin Access Control ID managed by the root module"
  type        = string
}
