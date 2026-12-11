variable "aws_region" {
  description = "Region for the keys. KMS keys only work in the region they are created in."
  type        = string
  default     = "ap-south-1"
}

variable "create_ecr_key" {
  description = "Create the sixth key hrms-ecr. Keep false until the PM approves it."
  type        = bool
  default     = false
}
