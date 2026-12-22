variable "trail_name" {
  description = "Name of the HRMS CloudTrail trail"
  type        = string
  default     = "hrms-staging-cloudtrail"
}

variable "logs_bucket_name" {
  description = "Existing S3 bucket for CloudTrail logs"
  type        = string
}

variable "kms_key_arn" {
  description = "KMS key ARN used specifically by CloudTrail"
  type        = string
}

variable "tags" {
  description = "Common resource tags"
  type        = map(string)
  default     = {}
}