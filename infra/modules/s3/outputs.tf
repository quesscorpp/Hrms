# HRMS S3 Bucket Outputs

output "bucket_names" {
  description = "Names of the HRMS S3 buckets"

  value = {
    for key, bucket in aws_s3_bucket.this :
    key => bucket.id
  }
}

output "bucket_arns" {
  description = "ARNs of the HRMS S3 buckets"

  value = {
    for key, bucket in aws_s3_bucket.this :
    key => bucket.arn
  }
}

output "documents_bucket_name" {
  description = "HRMS documents S3 bucket name"
  value       = aws_s3_bucket.this["documents"].id
}

output "payslips_bucket_name" {
  description = "HRMS payslips S3 bucket name"
  value       = aws_s3_bucket.this["payslips"].id
}

output "documents_bucket_arn" {
  description = "HRMS documents S3 bucket ARN"
  value       = aws_s3_bucket.this["documents"].arn
}

output "payslips_bucket_arn" {
  description = "HRMS payslips S3 bucket ARN"
  value       = aws_s3_bucket.this["payslips"].arn
}