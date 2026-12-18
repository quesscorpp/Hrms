variable "repositories" {
  type    = list(string)
  default = ["hrms-api", "hrms-web", "hrms-worker"]
}
variable "tags" {
  type    = map(string)
  default = {}
}
