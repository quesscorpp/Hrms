output "log_group_names" {
  description = "Names of the created CloudWatch log groups"
  value = {
    for name, log_group in aws_cloudwatch_log_group.this :
    name => log_group.name
  }
}

output "log_group_arns" {
  description = "ARNs of the created CloudWatch log groups"
  value = {
    for name, log_group in aws_cloudwatch_log_group.this :
    name => log_group.arn
  }
}

output "sns_topic_arn" {
  description = "ARN of the HRMS alerts SNS topic"
  value       = aws_sns_topic.alerts.arn
}
