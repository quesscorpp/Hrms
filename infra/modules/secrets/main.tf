resource "aws_secretsmanager_secret" "this" {
  for_each                = toset(var.secret_names)
  name                    = "hrms/${var.env}/${each.value}"
  recovery_window_in_days = 7
  kms_key_id              = var.kms_key_arn == "" ? null : var.kms_key_arn
  tags                    = var.tags
}

data "aws_caller_identity" "current" {}

locals {
  # Secrets Terraform creates, by exact ARN.
  managed_arns = [for s in aws_secretsmanager_secret.this : s.arn]
  # Secrets owned by someone else (e.g. Hemant's Sentry key). The six characters
  # at the end of a secret ARN are random, so they are matched with ?????? .
  extra_arns = [
    for n in var.extra_secret_names :
    "arn:aws:secretsmanager:${var.region}:${data.aws_caller_identity.current.account_id}:secret:hrms/${var.env}/${n}-??????"
  ]
}

# Read access for the ECS execution role (created in R-4). Skipped while the role name is empty.
# Exact secrets only: no wildcard, so other secrets under hrms/<env>/ stay unreadable.
resource "aws_iam_policy" "read_secrets" {
  count = var.execution_role_name == "" ? 0 : 1
  name  = "hrms-${var.env}-read-secrets"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["secretsmanager:GetSecretValue"]
      Resource = concat(local.managed_arns, local.extra_arns)
    }]
  })
}

resource "aws_iam_role_policy_attachment" "read_secrets" {
  count      = var.execution_role_name == "" ? 0 : 1
  role       = var.execution_role_name
  policy_arn = aws_iam_policy.read_secrets[0].arn
}

# The ECS execution role needs kms:Decrypt on the secrets key to read the secrets (R-3).
resource "aws_iam_role_policy" "decrypt_secrets_key" {
  count = var.execution_role_name == "" || var.kms_key_arn == "" ? 0 : 1
  name  = "decrypt-secrets-key"
  role  = var.execution_role_name

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["kms:Decrypt"]
      Resource = [var.kms_key_arn]
    }]
  })
}