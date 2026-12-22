output "security_hub_arn" {
  description = "ARN of the HRMS Security Hub account"
  value       = aws_securityhub_account.hrms.arn
}