variable "sns_topic_arn" {
  description = "Existing HRMS staging SNS topic ARN"
  type        = string
}

variable "tags" {
  description = "Common resource tags"
  type        = map(string)
  default     = {}
}