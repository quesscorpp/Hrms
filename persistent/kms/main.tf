provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      project = "hrms"
      env     = "persistent"
      owner   = "rahul"
    }
  }
}

data "aws_caller_identity" "current" {}

locals {
  account_id = data.aws_caller_identity.current.account_id

  base_keys = {
    rds     = "HRMS: encrypts the RDS PostgreSQL database, its snapshots and backups"
    redis   = "HRMS: encrypts the ElastiCache Redis cluster (at rest)"
    s3      = "HRMS: encrypts S3 buckets (state, static, docs, payslips, logs)"
    logs    = "HRMS: encrypts CloudWatch log groups"
    secrets = "HRMS: encrypts Secrets Manager secrets"
  }

  keys = var.create_ecr_key ? merge(local.base_keys, { ecr = "HRMS: encrypts ECR container image repositories" }) : local.base_keys
}

# Key policy. The first statement hands normal access control to IAM, so anyone who has a
# kms permission in their own IAM policy can use the key. The logs key also lets the
# CloudWatch Logs service use it, only for log groups in this account and region.
data "aws_iam_policy_document" "key" {
  for_each = local.keys

  statement {
    sid    = "EnableIamPolicies"
    effect = "Allow"

    principals {
      type        = "AWS"
      identifiers = ["arn:aws:iam::${local.account_id}:root"]
    }

    actions   = ["kms:*"]
    resources = ["*"]
  }

  dynamic "statement" {
    for_each = each.key == "logs" ? [1] : []

    content {
      sid    = "AllowCloudWatchLogs"
      effect = "Allow"

      principals {
        type        = "Service"
        identifiers = ["logs.${var.aws_region}.amazonaws.com"]
      }

      actions = [
        "kms:Encrypt*",
        "kms:Decrypt*",
        "kms:ReEncrypt*",
        "kms:GenerateDataKey*",
        "kms:Describe*",
      ]
      resources = ["*"]

      condition {
        test     = "ArnLike"
        variable = "kms:EncryptionContext:aws:logs:arn"
        values   = ["arn:aws:logs:${var.aws_region}:${local.account_id}:log-group:*"]
      }
    }
  }

  # Live statements copied as they are in AWS (added by hand on 18 Dec 2026), so code matches AWS.
  dynamic "statement" {
    for_each = each.key == "logs" ? [1] : []

    content {
      sid    = "AllowHRMSCloudTrailToEncryptLogs"
      effect = "Allow"

      principals {
        type        = "Service"
        identifiers = ["cloudtrail.amazonaws.com"]
      }

      actions   = ["kms:GenerateDataKey*"]
      resources = ["*"]

      condition {
        test     = "StringEquals"
        variable = "aws:SourceArn"
        values   = ["arn:aws:cloudtrail:${var.aws_region}:${local.account_id}:trail/${var.cloudtrail_name}"]
      }

      condition {
        test     = "StringLike"
        variable = "kms:EncryptionContext:aws:cloudtrail:arn"
        values   = ["arn:aws:cloudtrail:*:${local.account_id}:trail/*"]
      }
    }
  }

  dynamic "statement" {
    for_each = each.key == "logs" ? [1] : []

    content {
      sid    = "AllowHRMSCloudTrailToDescribeKey"
      effect = "Allow"

      principals {
        type        = "Service"
        identifiers = ["cloudtrail.amazonaws.com"]
      }

      actions   = ["kms:DescribeKey"]
      resources = ["*"]

      condition {
        test     = "StringEquals"
        variable = "aws:SourceArn"
        values   = ["arn:aws:cloudtrail:${var.aws_region}:${local.account_id}:trail/${var.cloudtrail_name}"]
      }
    }
  }

  dynamic "statement" {
    for_each = each.key == "logs" ? [1] : []

    content {
      sid    = "AllowHRMSCloudTrailToDecryptLogs"
      effect = "Allow"

      principals {
        type        = "Service"
        identifiers = ["cloudtrail.amazonaws.com"]
      }

      actions   = ["kms:Decrypt"]
      resources = ["*"]

      condition {
        test     = "StringEquals"
        variable = "aws:SourceArn"
        values   = ["arn:aws:cloudtrail:${var.aws_region}:${local.account_id}:trail/${var.cloudtrail_name}"]
      }
    }
  }

  dynamic "statement" {
    for_each = each.key == "s3" ? [1] : []

    content {
      sid    = "AllowHRMSConfigRoleToUseKey"
      effect = "Allow"

      principals {
        type        = "AWS"
        identifiers = ["arn:aws:iam::${local.account_id}:role/hrms-staging-aws-config-role"]
      }

      actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
      resources = ["*"]
    }
  }

  dynamic "statement" {
    for_each = each.key == "s3" ? [1] : []

    content {
      sid    = "AllowAWSConfigServiceToUseKey"
      effect = "Allow"

      principals {
        type        = "Service"
        identifiers = ["config.amazonaws.com"]
      }

      actions   = ["kms:Decrypt", "kms:GenerateDataKey"]
      resources = ["*"]

      condition {
        test     = "StringEquals"
        variable = "AWS:SourceAccount"
        values   = [local.account_id]
      }
    }
  }
}

resource "aws_kms_key" "this" {
  for_each = local.keys

  description             = each.value
  enable_key_rotation     = true
  deletion_window_in_days = 30
  policy                  = data.aws_iam_policy_document.key[each.key].json

  tags = {
    Name = "hrms-${each.key}"
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_kms_alias" "this" {
  for_each = aws_kms_key.this

  name          = "alias/hrms-${each.key}"
  target_key_id = each.value.key_id
}
