variable "env" {
  type = string
}
variable "secret_names" {
  description = "Secret shells to create. Values are set with the CLI, never in Terraform."
  type        = list(string)
  default     = ["db-url", "db-username", "db-password", "jwt-secret", "redis-url"]
}
variable "execution_role_name" {
  description = "ECS execution role from R-4. Leave empty until it exists; the access policy is then skipped."
  type        = string
  default     = ""
}
variable "account_id" {
  type    = string
  default = ""
}
variable "tags" {
  type    = map(string)
  default = {}
}
