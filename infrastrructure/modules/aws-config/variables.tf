variable "logs_bucket_name" {
  description = "Existing HRMS logs bucket for AWS Config delivery"
  type        = string
}

variable "tags" {
  description = "Tags applied to AWS Config resources"
  type        = map(string)
  default     = {}
}
variable "kms_key_arn" {
  description = "KMS key used to encrypt AWS Config delivery files"
  type        = string
}