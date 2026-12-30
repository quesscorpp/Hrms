variable "env" {
  type = string
}
variable "s3_bucket_arns" {
  description = "Buckets the app may read and write (from Hemant). Leave empty until they exist; the S3 policy is then skipped."
  type        = list(string)
  default     = []
}
variable "ses_identity_arns" {
  description = "SES identities the app may send from (from Hemant). Leave empty until they exist; the SES policy is then skipped."
  type        = list(string)
  default     = []
}
variable "tags" {
  type    = map(string)
  default = {}
}

variable "kms_key_arns" {
  description = "KMS keys the app may use to read and write encrypted buckets."
  type        = list(string)
  default     = []
}
