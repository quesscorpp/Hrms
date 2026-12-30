output "cluster_name" { value = aws_ecs_cluster.this.name }
output "cluster_arn" { value = aws_ecs_cluster.this.arn }
output "execution_role_name" { value = aws_iam_role.execution.name }
output "execution_role_arn" { value = aws_iam_role.execution.arn }
output "task_role_name" { value = aws_iam_role.task.name }
output "task_role_arn" { value = aws_iam_role.task.arn }
