resource "aws_s3_bucket_lifecycle_configuration" "this" {
  for_each = {
    for key, bucket in local.buckets : key => bucket
    if key != "static"
  }

  bucket = each.value
  # Payslips: move to Glacier after 365 days.
  dynamic "rule" {
    for_each = each.key == "payslips" ? [1] : []

    content {
      id     = "archive-payslips-after-365-days"
      status = "Enabled"

      filter {}

      transition {
        days          = 365
        storage_class = "GLACIER"
      }
    }
  }

  # Documents: delete temporary uploads after one day.
  dynamic "rule" {
    for_each = each.key == "documents" ? [1] : []

    content {
      id     = "delete-temporary-uploads-after-one-day"
      status = "Enabled"

      filter {
        prefix = "uploads/temp/"
      }

      expiration {
        days = 1
      }

      noncurrent_version_expiration {
        noncurrent_days = 1
      }

      abort_incomplete_multipart_upload {
        days_after_initiation = 1
      }
    }
  }

  # Logs: expire staging infrastructure logs after 90 days.
  dynamic "rule" {
    for_each = each.key == "logs" ? [1] : []

    content {
      id     = "expire-logs-after-90-days"
      status = "Enabled"

      filter {}

      expiration {
        days = 90
      }

      noncurrent_version_expiration {
        noncurrent_days = 90
      }

      abort_incomplete_multipart_upload {
        days_after_initiation = 1
      }
    }
  }
}
