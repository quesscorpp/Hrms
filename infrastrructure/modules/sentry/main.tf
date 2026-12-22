resource "aws_secretsmanager_secret" "sentry_dsn" {
  name        = "hrms/staging/sentry-dsn"
  description = "Sentry DSN for HRMS staging API and worker"

  # Omit kms_key_id to use the AWS managed
  # Secrets Manager encryption key.

  recovery_window_in_days = 7

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    Application = "hrms-api"
    ManagedBy   = "Terraform"
    Owner       = "Quess corp"
  }

  lifecycle {
    prevent_destroy = true
  }
}
