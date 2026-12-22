
# Dedicated S3 bucket for HRMS staging ALB access logs.
# This bucket uses SSE-S3, not the shared S3 module's SSE-KMS configuration.

resource "aws_s3_bucket" "alb_access_logs" {
  bucket        = "quesscorp-hrms-alb-access-logs-staging-056816919054"
  force_destroy = false

  tags = {
    Name        = "quesscorp-hrms-alb-access-logs-staging-056816919054"
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
    Owner       = "QuessCorp"
    Purpose     = "ALB access logs"
  }

  lifecycle {
    prevent_destroy = true
  }
}

# Block all public access.
resource "aws_s3_bucket_public_access_block" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Enforce bucket-owner ownership.
resource "aws_s3_bucket_ownership_controls" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

# Enable versioning.
resource "aws_s3_bucket_versioning" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  versioning_configuration {
    status = "Enabled"
  }
}

# ALB access logs require SSE-S3.
resource "aws_s3_bucket_server_side_encryption_configuration" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# Allow only the ELB log-delivery service to write ALB logs.
# Deny insecure transport.
resource "aws_s3_bucket_policy" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  policy = jsonencode({
    Version = "2012-10-17"

    Statement = [
      {
        Sid    = "AllowALBLogDelivery"
        Effect = "Allow"

        Principal = {
          Service = "logdelivery.elasticloadbalancing.amazonaws.com"
        }

        Action = "s3:PutObject"

        Resource = "${aws_s3_bucket.alb_access_logs.arn}/AWSLogs/056816919054/*"

        Condition = {
          ArnLike = {
            "aws:SourceArn" = "arn:aws:elasticloadbalancing:ap-south-1:056816919054:loadbalancer/*"
          }
        }
      },
      {
        Sid       = "DenyInsecureTransport"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"

        Resource = [
          aws_s3_bucket.alb_access_logs.arn,
          "${aws_s3_bucket.alb_access_logs.arn}/*"
        ]

        Condition = {
          Bool = {
            "aws:SecureTransport" = "false"
          }
        }
      }
    ]
  })

  depends_on = [
    aws_s3_bucket_public_access_block.alb_access_logs
  ]
}

# Automatically expire ALB access logs after 90 days.
# Also expire noncurrent object versions after 90 days.
resource "aws_s3_bucket_lifecycle_configuration" "alb_access_logs" {
  bucket = aws_s3_bucket.alb_access_logs.id

  rule {
    id     = "expire-alb-access-logs-after-90-days"
    status = "Enabled"

    filter {
      prefix = "AWSLogs/056816919054/"
    }

    expiration {
      days = 90
    }

    noncurrent_version_expiration {
      noncurrent_days = 90
    }
  }

  depends_on = [
    aws_s3_bucket_versioning.alb_access_logs
  ]
}

