output "web_acl_arn" {
  description = "Give this ARN to Julius for CloudFront (J-8)."
  value       = aws_wafv2_web_acl.this.arn
}

output "web_acl_name" {
  value = aws_wafv2_web_acl.this.name
}

output "log_group_name" {
  value = aws_cloudwatch_log_group.waf.name
}
