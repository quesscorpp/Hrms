locals {
  alert_rules = {
    root-login = {
      description = "Detect AWS root account console logins"

      pattern = {
        source        = ["aws.signin"]
        "detail-type" = ["AWS Console Sign In via CloudTrail"]

        detail = {
          eventSource = ["signin.amazonaws.com"]
          eventName   = ["ConsoleLogin"]

          userIdentity = {
            type = ["Root"]
          }
        }
      }
    }

    iam-changes = {
      description = "Detect IAM configuration changes"

      pattern = {
        source        = ["aws.iam"]
        "detail-type" = ["AWS API Call via CloudTrail"]

        detail = {
          eventSource = ["iam.amazonaws.com"]

          eventName = [
            "CreateUser",
            "DeleteUser",
            "CreateAccessKey",
            "DeleteAccessKey",
            "CreateLoginProfile",
            "DeleteLoginProfile",
            "AttachUserPolicy",
            "DetachUserPolicy",
            "AttachRolePolicy",
            "DetachRolePolicy",
            "PutUserPolicy",
            "PutRolePolicy",
            "CreatePolicy",
            "DeletePolicy"
          ]
        }
      }
    }

    s3-public-access-changes = {
      description = "Detect S3 bucket policy and public access configuration changes"

      pattern = {
        source        = ["aws.s3"]
        "detail-type" = ["AWS API Call via CloudTrail"]

        detail = {
          eventSource = ["s3.amazonaws.com"]

          eventName = [
            "PutBucketAcl",
            "PutBucketPolicy",
            "DeleteBucketPolicy",
            "PutBucketPublicAccessBlock",
            "DeletePublicAccessBlock"
          ]
        }
      }
    }

    guardduty-findings = {
      description = "Detect GuardDuty security findings"

      pattern = {
        source        = ["aws.guardduty"]
        "detail-type" = ["GuardDuty Finding"]
      }
    }

    securityhub-findings = {
      description = "Detect AWS Security Hub findings"

      pattern = {
        source        = ["aws.securityhub"]
        "detail-type" = ["Security Hub Findings - Imported"]
      }
    }
  }
}

resource "aws_cloudwatch_event_rule" "alerts" {
  for_each = local.alert_rules

  name          = "hrms-staging-${each.key}"
  description   = each.value.description
  event_pattern = jsonencode(each.value.pattern)

  tags = var.tags
}

resource "aws_cloudwatch_event_target" "sns" {
  for_each = aws_cloudwatch_event_rule.alerts

  rule      = each.value.name
  target_id = "hrms-staging-sns"
  arn       = var.sns_topic_arn
}
