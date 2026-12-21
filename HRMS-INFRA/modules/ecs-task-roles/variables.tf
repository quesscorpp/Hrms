
variable "documents_bucket_arn" {
  description = "ARN of the HRMS staging documents S3 bucket"
  type        = string
}

variable "documents_kms_key_arn" {
  description = "ARN of the HRMS staging documents KMS key"
  type        = string
}
