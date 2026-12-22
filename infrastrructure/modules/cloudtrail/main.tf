resource "aws_cloudtrail" "hrms" {
  name           = var.trail_name
  s3_bucket_name = var.logs_bucket_name
  s3_key_prefix  = "cloudtrail"
  kms_key_id     = var.kms_key_arn

  include_global_service_events = true
  is_multi_region_trail         = true
  enable_logging                = true
  enable_log_file_validation    = true

  tags = var.tags
}