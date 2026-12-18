
output "sentry_secret_arn" {
  description = "ARN of the HRMS staging Sentry DSN secret"
  value       = aws_secretsmanager_secret.sentry_dsn.arn
}

output "sentry_secret_name" {
  description = "Name of the HRMS staging Sentry DSN secret"
  value       = aws_secretsmanager_secret.sentry_dsn.name
}
