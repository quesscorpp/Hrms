
output "source_backup_vault_arn" {
  description = "Mumbai AWS Backup vault ARN"
  value       = aws_backup_vault.source.arn
}

output "destination_backup_vault_arn" {
  description = "Singapore DR backup vault ARN"
  value       = aws_backup_vault.destination.arn
}

output "backup_plan_id" {
  description = "HRMS daily RDS backup plan ID"
  value       = aws_backup_plan.rds.id
}

output "backup_iam_role_arn" {
  description = "AWS Backup service role ARN"
  value       = aws_iam_role.backup.arn
}

output "destination_kms_key_arn" {
  description = "Singapore backup encryption KMS key ARN"
  value       = aws_kms_key.destination_backup.arn
}
