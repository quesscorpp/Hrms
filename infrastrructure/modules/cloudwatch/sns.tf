resource "aws_sns_topic" "alerts" {
  name = "hrms-${var.environment}-alerts"

  policy = jsonencode({
    Version = "2008-10-17"
    Id      = "__default_policy_ID"

    Statement = [
      # Preserve the existing AWS default SNS topic permissions
      {
        Sid    = "__default_statement_ID"
        Effect = "Allow"

        Principal = {
          AWS = "*"
        }

        Action = [
          "SNS:GetTopicAttributes",
          "SNS:SetTopicAttributes",
          "SNS:AddPermission",
          "SNS:RemovePermission",
          "SNS:DeleteTopic",
          "SNS:Subscribe",
          "SNS:ListSubscriptionsByTopic",
          "SNS:Publish"
        ]

        Resource = "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"

        Condition = {
          StringEquals = {
            "AWS:SourceOwner" = "056816919054"
          }
        }
      },

      # Allow HRMS EventBridge security rules to publish
      {
        Sid    = "AllowEventBridgePublish"
        Effect = "Allow"

        Principal = {
          Service = "events.amazonaws.com"
        }

        Action   = "SNS:Publish"
        Resource = "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"

        Condition = {
          ArnEquals = {
            "aws:SourceArn" = [
              "arn:aws:events:ap-south-1:056816919054:rule/hrms-staging-guardduty-findings",
              "arn:aws:events:ap-south-1:056816919054:rule/hrms-staging-iam-changes",
              "arn:aws:events:ap-south-1:056816919054:rule/hrms-staging-root-login",
              "arn:aws:events:ap-south-1:056816919054:rule/hrms-staging-s3-public-access-changes",
              "arn:aws:events:ap-south-1:056816919054:rule/hrms-staging-securityhub-findings"
            ]
          }
        }
      },

      # Allow AWS Budgets to publish budget alerts
      {
        Sid    = "AllowBudgetsPublish"
        Effect = "Allow"

        Principal = {
          Service = "budgets.amazonaws.com"
        }

        Action   = "SNS:Publish"
        Resource = "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"

        Condition = {
          StringEquals = {
            "aws:SourceAccount" = "056816919054"
          }

          ArnLike = {
            "aws:SourceArn" = "arn:aws:budgets::056816919054:*"
          }
        }
      }
    ]
  })

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-alerts"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# HRMS security alert email subscription
resource "aws_sns_topic_subscription" "security_alerts_email" {
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = "hrmsalarmstest@gmail.com"
}
