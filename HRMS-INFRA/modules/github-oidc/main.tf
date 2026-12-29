
# ==========================================
# HRMS GITHUB OIDC CONFIGURATION
# ==========================================

# 1. GET GITHUB OIDC TLS CERTIFICATE

data "tls_certificate" "github" {
  url = "https://token.actions.githubusercontent.com"
}


# ==========================================
# 2. CREATE GITHUB OIDC IDENTITY PROVIDER
# ==========================================

resource "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"

  client_id_list = [
    "sts.amazonaws.com"
  ]

  thumbprint_list = [
    data.tls_certificate.github.certificates[0].sha1_fingerprint
  ]

  tags = {
    Name        = "hrms-github-oidc"
    Project     = "HRMS"
    Environment = "staging"
  }
}


# ==========================================
# 3. CREATE GITHUB ACTIONS IAM DEPLOY ROLE
# ==========================================

resource "aws_iam_role" "github_deploy" {
  name = "hrms-staging-deploy"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"

    Statement = [
      {
        Effect = "Allow"

        Principal = {
          Federated = aws_iam_openid_connect_provider.github.arn
        }

        Action = "sts:AssumeRoleWithWebIdentity"

        Condition = {
          StringEquals = {
            "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"

            "token.actions.githubusercontent.com:sub" = [
              "repo:quesscorpp@364285531/Hrms@1386872129:environment:staging",
              "repo:quesscorpp@364285531/Hrms@1386872129:ref:refs/heads/main",
              "repo:quesscorpp/Hrms:ref:refs/heads/main",
              "repo:quesscorpp/Hrms:environment:staging"
            ]
          }
        }
      }
    ]
  })

  tags = {
    Name        = "hrms-staging-deploy"
    Project     = "HRMS"
    Environment = "staging"
  }
}
