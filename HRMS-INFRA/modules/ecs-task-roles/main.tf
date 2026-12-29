
# ECS Task Trust Policy
data "aws_iam_policy_document" "ecs_task_assume_role" {
  statement {
    effect = "Allow"

    actions = [
      "sts:AssumeRole"
    ]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

# API Task Role
resource "aws_iam_role" "api" {
  name               = "hrms-staging-api-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_task_assume_role.json

  tags = {
    Name        = "hrms-staging-api-task"
    Environment = "staging"
    Project     = "HRMS"
  }
}

# Web Task Role
resource "aws_iam_role" "web" {
  name               = "hrms-staging-web-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_task_assume_role.json

  tags = {
    Name        = "hrms-staging-web-task"
    Environment = "staging"
    Project     = "HRMS"
  }
}

# Worker Task Role
resource "aws_iam_role" "worker" {
  name               = "hrms-staging-worker-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_task_assume_role.json

  tags = {
    Name        = "hrms-staging-worker-task"
    Environment = "staging"
    Project     = "HRMS"
  }
}

# API permissions: S3, SES and KMS
data "aws_iam_policy_document" "api_permissions" {

  # S3 Bucket Listing
  statement {
    sid    = "HRMSDocumentBucketListing"
    effect = "Allow"

    actions = [
      "s3:ListBucket"
    ]

    resources = [
      var.documents_bucket_arn
    ]
  }

  # S3 Document Object Access
  statement {
    sid    = "HRMSDocumentObjectAccess"
    effect = "Allow"

    actions = [
      "s3:GetObject",
      "s3:PutObject",
      "s3:DeleteObject",
      "s3:GetObjectTagging"
    ]

    resources = [
      "${var.documents_bucket_arn}/*"
    ]
  }

  # SES Email Sending - Sender and Recipient
  statement {
    sid    = "HRMSEmailSending"
    effect = "Allow"

    actions = [
      "ses:SendEmail",
      "ses:SendTemplatedEmail"
    ]

    resources = [
      "arn:aws:ses:ap-south-1:056816919054:identity/kovuru.hemanth.product@qmail.quesscorp.com",
      "arn:aws:ses:ap-south-1:056816919054:identity/naresh.veeranki.product@qmail.quesscorp.com",
      "arn:aws:ses:ap-south-1:056816919054:identity/pattanaiksrilekha777@gmail.com",
      "arn:aws:ses:ap-south-1:056816919054:identity/hrmssuperadmin@gmail.com"
    ]
  }

  # SES Password Reset Template
  statement {
    sid    = "HRMSPasswordResetTemplate"
    effect = "Allow"

    actions = [
      "ses:SendTemplatedEmail"
    ]

    resources = [
      "arn:aws:ses:ap-south-1:056816919054:template/PasswordResetTemplate"
    ]
  }

  # KMS Encryption and Decryption Access
  statement {
    sid    = "HRMSDocumentKMSAccess"
    effect = "Allow"

    actions = [
      "kms:Decrypt",
      "kms:GenerateDataKey"
    ]

    resources = [
      var.documents_kms_key_arn
    ]
  }
}

resource "aws_iam_policy" "api_permissions" {
  name        = "hrms-staging-api-task-policy"
  description = "S3 document and SES permissions for HRMS API task"

  policy = data.aws_iam_policy_document.api_permissions.json

  tags = {
    Name        = "hrms-staging-api-task-policy"
    Environment = "staging"
    Project     = "HRMS"
  }
}

resource "aws_iam_role_policy_attachment" "api_permissions" {
  role       = aws_iam_role.api.name
  policy_arn = aws_iam_policy.api_permissions.arn
}
