resource "aws_secretsmanager_secret" "initial_admin_password" {
  name        = "hrms/staging/initial-admin-password"
  description = "HRMS staging initial admin password"

  recovery_window_in_days = 7

  lifecycle {
    prevent_destroy = true
  }
}