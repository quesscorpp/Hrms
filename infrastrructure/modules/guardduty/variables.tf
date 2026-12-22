variable "finding_publishing_frequency" {
  description = "Frequency for publishing GuardDuty findings"
  type        = string
  default     = "FIFTEEN_MINUTES"

  validation {
    condition = contains(
      ["FIFTEEN_MINUTES", "ONE_HOUR", "SIX_HOURS"],
      var.finding_publishing_frequency
    )
    error_message = "Use FIFTEEN_MINUTES, ONE_HOUR, or SIX_HOURS."
  }
}

variable "tags" {
  description = "Common resource tags"
  type        = map(string)
  default     = {}
}