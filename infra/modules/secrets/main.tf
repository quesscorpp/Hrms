resource "aws_secretsmanager_secret" "this" {
  for_each                = toset(var.secret_names)
  name                    = "hrms/${var.env}/${each.value}"
  recovery_window_in_days = 7
  tags                    = var.tags
}

# Read access for the ECS execution role (created in R-4). Skipped while the role name is empty.
resource "aws_iam_policy" "read_secrets" {
  count = var.execution_role_name == "" ? 0 : 1
  name  = "hrms-${var.env}-read-secrets"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["secretsmanager:GetSecretValue"]
      Resource = "arn:aws:secretsmanager:ap-south-1:${var.account_id}:secret:hrms/${var.env}/*"
    }]
  })
}

resource "aws_iam_role_policy_attachment" "read_secrets" {
  count      = var.execution_role_name == "" ? 0 : 1
  role       = var.execution_role_name
  policy_arn = aws_iam_policy.read_secrets[0].arn
}
