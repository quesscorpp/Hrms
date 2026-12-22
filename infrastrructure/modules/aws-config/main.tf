resource "aws_iam_role" "config" {
  name = "hrms-staging-aws-config-role"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Principal = {
        Service = "config.amazonaws.com"
      }
      Action = "sts:AssumeRole"
    }]
  })

  tags = var.tags
}

resource "aws_iam_role_policy_attachment" "config" {
  role       = aws_iam_role.config.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWS_ConfigRole"
}

resource "aws_config_configuration_recorder" "hrms" {
  name     = "hrms-staging-config-recorder"
  role_arn = aws_iam_role.config.arn

  recording_group {
    all_supported                 = true
    include_global_resource_types = true
  }

  depends_on = [
    aws_iam_role_policy_attachment.config
  ]
}

resource "aws_config_delivery_channel" "hrms" {
  name           = "hrms-staging-config-delivery"
  s3_bucket_name = var.logs_bucket_name
  s3_key_prefix  = "config"
  s3_kms_key_arn = var.kms_key_arn

  depends_on = [
    aws_config_configuration_recorder.hrms
  ]
}

resource "aws_config_configuration_recorder_status" "hrms" {
  name       = aws_config_configuration_recorder.hrms.name
  is_enabled = true

  depends_on = [
    aws_config_delivery_channel.hrms
  ]
}

locals {
  managed_rules = {
    s3-public-read     = "S3_BUCKET_PUBLIC_READ_PROHIBITED"
    s3-public-write    = "S3_BUCKET_PUBLIC_WRITE_PROHIBITED"
    root-mfa           = "ROOT_ACCOUNT_MFA_ENABLED"
    iam-user-mfa       = "IAM_USER_MFA_ENABLED"
    rds-encryption     = "RDS_STORAGE_ENCRYPTED"
    cloudtrail-enabled = "CLOUD_TRAIL_ENABLED"
  }
}

resource "aws_config_config_rule" "managed" {
  for_each = local.managed_rules

  name = "hrms-staging-${each.key}"

  source {
    owner             = "AWS"
    source_identifier = each.value
  }

  depends_on = [
    aws_config_configuration_recorder_status.hrms
  ]

  tags = var.tags
}
