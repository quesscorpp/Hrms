# S3 bucket configuration

locals {
  buckets = {
    static    = var.static_bucket_name
    documents = var.documents_bucket_name
    payslips  = var.payslips_bucket_name
    logs      = var.logs_bucket_name
  }
}

# Create S3 buckets
resource "aws_s3_bucket" "this" {
  for_each = local.buckets

  bucket        = each.value
  force_destroy = false

  tags = merge(var.tags, {
    Name        = each.value
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })

  # Prevent accidental bucket deletion
  lifecycle {
    prevent_destroy = true
  }
}

# Block all public access
resource "aws_s3_bucket_public_access_block" "this" {
  for_each = aws_s3_bucket.this

  bucket = each.value.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Enforce bucket owner ownership
resource "aws_s3_bucket_ownership_controls" "this" {
  for_each = aws_s3_bucket.this

  bucket = each.value.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

# Enable bucket versioning
resource "aws_s3_bucket_versioning" "this" {
  for_each = aws_s3_bucket.this

  bucket = each.value.id

  versioning_configuration {
    status = "Enabled"
  }
}

# Enable server-side encryption using AWS KMS (SSE-KMS)
resource "aws_s3_bucket_server_side_encryption_configuration" "this" {
  for_each = aws_s3_bucket.this

  bucket = each.value.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = var.kms_key_arn
    }

    bucket_key_enabled = true
  }
}

# Enforce HTTPS and allow CloudTrail and AWS Config to deliver logs
resource "aws_s3_bucket_policy" "https_only" {
  for_each = aws_s3_bucket.this

  bucket = each.value.id

  policy = jsonencode({
    Version = "2012-10-17"

    Statement = concat(
      [
        {
          Sid       = "DenyInsecureTransport"
          Effect    = "Deny"
          Principal = "*"
          Action    = "s3:*"

          Resource = [
            each.value.arn,
            "${each.value.arn}/*"
          ]

          Condition = {
            Bool = {
              "aws:SecureTransport" = "false"
            }
          }
        }
      ],

      each.key == "logs" ? [
        # CloudTrail bucket ACL check
        {
          Sid    = "AWSCloudTrailAclCheck"
          Effect = "Allow"

          Principal = {
            Service = "cloudtrail.amazonaws.com"
          }

          Action   = "s3:GetBucketAcl"
          Resource = each.value.arn

          Condition = {
            StringEquals = {
              "aws:SourceArn" = "arn:aws:cloudtrail:ap-south-1:056816919054:trail/hrms-staging-cloudtrail"
            }
          }
        },

        # CloudTrail log delivery
        {
          Sid    = "AWSCloudTrailWrite"
          Effect = "Allow"

          Principal = {
            Service = "cloudtrail.amazonaws.com"
          }

          Action   = "s3:PutObject"
          Resource = "${each.value.arn}/cloudtrail/AWSLogs/056816919054/*"

          Condition = {
            StringEquals = {
              "s3:x-amz-acl"  = "bucket-owner-full-control"
              "aws:SourceArn" = "arn:aws:cloudtrail:ap-south-1:056816919054:trail/hrms-staging-cloudtrail"
            }
          }
        },

        # AWS Config bucket ACL check
        {
          Sid    = "AWSConfigBucketPermissionsCheck"
          Effect = "Allow"

          Principal = {
            Service = "config.amazonaws.com"
          }

          Action   = "s3:GetBucketAcl"
          Resource = each.value.arn

          Condition = {
            StringEquals = {
              "AWS:SourceAccount" = "056816919054"
            }
          }
        },

        # AWS Config bucket existence check
        {
          Sid    = "AWSConfigBucketExistenceCheck"
          Effect = "Allow"

          Principal = {
            Service = "config.amazonaws.com"
          }

          Action   = "s3:ListBucket"
          Resource = each.value.arn

          Condition = {
            StringEquals = {
              "AWS:SourceAccount" = "056816919054"
            }
          }
        },

        # AWS Config configuration history and snapshot delivery
        {
          Sid    = "AWSConfigBucketDelivery"
          Effect = "Allow"

          Principal = {
            Service = "config.amazonaws.com"
          }

          Action   = "s3:PutObject"
          Resource = "${each.value.arn}/config/AWSLogs/056816919054/Config/*"

          Condition = {
            StringEquals = {
              "s3:x-amz-acl"      = "bucket-owner-full-control"
              "AWS:SourceAccount" = "056816919054"
            }
          }
        }
      ] : []
    )
  })

  depends_on = [
    aws_s3_bucket_public_access_block.this
  ]
}
