locals {
  oauth = length(var.callback_urls) > 0
}

resource "aws_cognito_user_pool" "this" {
  name                     = "hrms-${var.env}"
  username_attributes      = ["email"]
  auto_verified_attributes = ["email"]
  mfa_configuration        = "OPTIONAL"
  deletion_protection      = var.deletion_protection

  admin_create_user_config {
    allow_admin_create_user_only = true
  }

  password_policy {
    minimum_length    = 12
    require_lowercase = true
    require_uppercase = true
    require_numbers   = true
    require_symbols   = true
  }

  # Authenticator app (TOTP) only. No SMS, so no SMS cost or setup.
  software_token_mfa_configuration {
    enabled = true
  }
}

# Roles the app can read from the login token (cognito:groups).
resource "aws_cognito_user_group" "this" {
  for_each     = toset(["SuperAdmin", "FinanceAdmin", "HR"])
  name         = each.key
  user_pool_id = aws_cognito_user_pool.this.id
  description  = "HRMS role: ${each.key}"
}

resource "aws_cognito_user_pool_client" "web" {
  name                          = "hrms-${var.env}-web"
  user_pool_id                  = aws_cognito_user_pool.this.id
  generate_secret               = false
  prevent_user_existence_errors = "ENABLED"
  enable_token_revocation       = true
  explicit_auth_flows           = ["ALLOW_USER_SRP_AUTH", "ALLOW_REFRESH_TOKEN_AUTH"]
  supported_identity_providers  = ["COGNITO"]
  callback_urls                 = var.callback_urls
  logout_urls                   = var.logout_urls

  allowed_oauth_flows_user_pool_client = local.oauth
  allowed_oauth_flows                  = local.oauth ? ["code"] : []
  allowed_oauth_scopes                 = local.oauth ? ["openid", "email", "profile"] : []
}
