
terraform {
  required_providers {
    aws = {
      source = "hashicorp/aws"

      configuration_aliases = [
        aws.destination
      ]
    }
  }
}

# KMS KEY - MUMBAI BACKUP VAULT

resource "aws_kms_key" "source_backup" {
  description             = "HRMS staging AWS Backup encryption - Mumbai"
  deletion_window_in_days = 30
  enable_key_rotation     = true

  tags = {
    Name        = "hrms-staging-backup-mumbai"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  }
}

resource "aws_kms_alias" "source_backup" {
  name          = "alias/hrms-staging-backup"
  target_key_id = aws_kms_key.source_backup.key_id
}

# KMS KEY - SINGAPORE BACKUP VAULT

resource "aws_kms_key" "destination_backup" {
  provider = aws.destination

  description             = "HRMS staging AWS Backup encryption - Singapore"
  deletion_window_in_days = 30
  enable_key_rotation     = true

  tags = {
    Name        = "hrms-staging-backup-singapore"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  }
}

resource "aws_kms_alias" "destination_backup" {
  provider = aws.destination

  name          = "alias/hrms-staging-backup"
  target_key_id = aws_kms_key.destination_backup.key_id
}

# BACKUP VAULT - MUMBAI

resource "aws_backup_vault" "source" {
  name        = "hrms-staging-backup-vault"
  kms_key_arn = aws_kms_key.source_backup.arn

  tags = {
    Name        = "hrms-staging-backup-vault"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# BACKUP VAULT - SINGAPORE

resource "aws_backup_vault" "destination" {
  provider = aws.destination

  name        = "hrms-staging-backup-vault-dr"
  kms_key_arn = aws_kms_key.destination_backup.arn

  tags = {
    Name        = "hrms-staging-backup-vault-dr"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# VAULT LOCK - SINGAPORE (GOVERNANCE MODE)

resource "aws_backup_vault_lock_configuration" "destination" {
  provider = aws.destination

  backup_vault_name  = aws_backup_vault.destination.name
  min_retention_days = 35
  max_retention_days = 365
}

# AWS BACKUP IAM ROLE

resource "aws_iam_role" "backup" {
  name = "hrms-staging-aws-backup-role"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Principal = {
        Service = "backup.amazonaws.com"
      }
      Action = "sts:AssumeRole"
    }]
  })

  tags = {
    Project     = "HRMS"
    Environment = var.environment
  }
}

# AWS MANAGED BACKUP POLICY

resource "aws_iam_role_policy_attachment" "backup" {
  role = aws_iam_role.backup.name

  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSBackupServiceRolePolicyForBackup"
}

# AWS MANAGED RESTORE POLICY

resource "aws_iam_role_policy_attachment" "restore" {
  role = aws_iam_role.backup.name

  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSBackupServiceRolePolicyForRestores"
}

# KMS PERMISSIONS FOR ENCRYPTED BACKUPS AND CROSS-REGION COPY

resource "aws_iam_role_policy" "backup_kms" {
  name = "hrms-staging-backup-kms-permissions"
  role = aws_iam_role.backup.id

  policy = jsonencode({
    Version = "2012-10-17"

    Statement = [
      {
        Sid    = "AllowBackupKMSOperations"
        Effect = "Allow"

        Action = [
          "kms:DescribeKey",
          "kms:Decrypt",
          "kms:Encrypt",
          "kms:GenerateDataKey",
          "kms:GenerateDataKeyWithoutPlaintext",
          "kms:ReEncrypt*"
        ]

        Resource = [
          var.rds_kms_key_arn,
          aws_kms_key.source_backup.arn,
          aws_kms_key.destination_backup.arn
        ]
      },
      {
        Sid    = "AllowBackupGrantCreation"
        Effect = "Allow"

        Action = [
          "kms:CreateGrant"
        ]

        Resource = [
          var.rds_kms_key_arn,
          aws_kms_key.source_backup.arn,
          aws_kms_key.destination_backup.arn
        ]

        Condition = {
          Bool = {
            "kms:GrantIsForAWSResource" = "true"
          }
        }
      }
    ]
  })
}

# DAILY BACKUP PLAN - 35 DAYS

resource "aws_backup_plan" "rds" {
  name = "hrms-staging-rds-daily-backup"

  rule {
    rule_name         = "hrms-staging-rds-daily"
    target_vault_name = aws_backup_vault.source.name

    # Daily at 16:00 UTC (21:30 IST)
    schedule = "cron(0 16 * * ? *)"

    lifecycle {
      delete_after = 35
    }

    copy_action {
      destination_vault_arn = aws_backup_vault.destination.arn

      lifecycle {
        delete_after = 35
      }
    }
  }

  tags = {
    Project     = "HRMS"
    Environment = var.environment
    ManagedBy   = "Terraform"
  }
}

# BACKUP SELECTION - HRMS RDS DATABASE

resource "aws_backup_selection" "rds" {
  name         = "hrms-staging-rds-selection"
  plan_id      = aws_backup_plan.rds.id
  iam_role_arn = aws_iam_role.backup.arn

  resources = [
    var.rds_arn
  ]
}
