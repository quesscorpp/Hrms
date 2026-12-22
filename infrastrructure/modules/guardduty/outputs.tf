output "detector_id" {
  description = "GuardDuty detector ID"
  value       = aws_guardduty_detector.hrms.id
}

output "detector_arn" {
  description = "GuardDuty detector ARN"
  value       = aws_guardduty_detector.hrms.arn
}