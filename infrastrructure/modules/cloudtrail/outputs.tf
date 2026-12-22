output "trail_id" {
  description = "CloudTrail trail ID"
  value       = aws_cloudtrail.hrms.id
}

output "trail_arn" {
  description = "CloudTrail trail ARN"
  value       = aws_cloudtrail.hrms.arn
}

output "trail_name" {
  description = "CloudTrail trail name"
  value       = aws_cloudtrail.hrms.name
}