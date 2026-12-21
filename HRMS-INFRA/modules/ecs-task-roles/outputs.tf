output "api_task_role_arn" {
  description = "ARN of the HRMS staging API task role"
  value       = aws_iam_role.api.arn
}

output "web_task_role_arn" {
  description = "ARN of the HRMS staging Web task role"
  value       = aws_iam_role.web.arn
}

output "worker_task_role_arn" {
  description = "ARN of the HRMS staging Worker task role"
  value       = aws_iam_role.worker.arn
}
