variable "env" {
  type = string
}
variable "secret_names" {
  description = "Secret shells to create. Values are set with the CLI, never in Terraform."
  type        = list(string)
  default     = ["db-url", "db-username", "db-password", "jwt-secret", "redis-url", "redis-auth-token"]
}
variable "execution_role_name" {
  description = "ECS execution role from R-4. Leave empty until it exists; the access policy is then skipped."
  type        = string
  default     = ""
}
variable "extra_secret_names" {
  description = "Secrets created outside this module that the app may also read (names after hrms/<env>/)."
  type        = list(string)
  default     = ["sentry-dsn"]
}
variable "region" {
  type    = string
  default = "ap-south-1"
}
variable "tags" {
  type    = map(string)
  default = {}
}

variable "kms_key_arn" {
  description = "KMS key (alias hrms-secrets, from R-2) that encrypts the secrets. Empty keeps the AWS default key."
  type        = string
  default     = ""
}
