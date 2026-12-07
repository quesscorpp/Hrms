variable "repositories" {
  type    = list(string)
  default = ["hrms-api", "hrms-web"]
}
variable "tags" {
  type    = map(string)
  default = {}
}
