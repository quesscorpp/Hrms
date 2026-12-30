output "key_arns" {
  description = "ARN of each key. ARNs are not secret. Share the s3 one with Julius, the rds/redis/s3/logs ones with Hemant."
  value       = { for k, v in aws_kms_key.this : k => v.arn }
}

output "key_aliases" {
  description = "Alias of each key"
  value       = { for k, v in aws_kms_alias.this : k => v.name }
}

output "s3_key_arn" {
  description = "The key Julius asked for (state bucket / S3 buckets)"
  value       = aws_kms_key.this["s3"].arn
}
