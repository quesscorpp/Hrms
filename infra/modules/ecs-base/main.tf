# Both roles are assumed by ECS tasks.
data "aws_iam_policy_document" "ecs_tasks_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

# Execution role: used by ECS itself to pull images and write logs.
# The read-secrets policy is attached to it later by the secrets module (R-7 step 11).
resource "aws_iam_role" "execution" {
  name               = "hrms-${var.env}-ecs-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
  tags               = var.tags
}

resource "aws_iam_role_policy_attachment" "execution_managed" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

# Task role: used by the running app. No keys are stored in the app.
resource "aws_iam_role" "task" {
  name               = "hrms-${var.env}-ecs-task"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
  tags               = var.tags
}

resource "aws_iam_role_policy" "task_s3" {
  count = length(var.s3_bucket_arns) == 0 ? 0 : 1
  name  = "s3-access"
  role  = aws_iam_role.task.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat(
      [
        {
          Effect   = "Allow"
          Action   = ["s3:ListBucket"]
          Resource = var.s3_bucket_arns
        },
        {
          Effect   = "Allow"
          Action   = ["s3:GetObject", "s3:PutObject"]
          Resource = [for a in var.s3_bucket_arns : "${a}/*"]
        }
      ],
      length(var.kms_key_arns) == 0 ? [] : [
        {
          Effect   = "Allow"
          Action   = ["kms:Decrypt", "kms:GenerateDataKey"]
          Resource = var.kms_key_arns
        }
      ]
    )
  })
}

resource "aws_iam_role_policy" "task_ses" {
  count = length(var.ses_identity_arns) == 0 ? 0 : 1
  name  = "ses-send"
  role  = aws_iam_role.task.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["ses:SendEmail", "ses:SendTemplatedEmail"]
      Resource = var.ses_identity_arns
    }]
  })
}

# Cluster. Container Insights is on (R-5): CPU, memory and task metrics in CloudWatch.
resource "aws_ecs_cluster" "this" {
  name = "hrms-${var.env}"
  setting {
    name  = "containerInsights"
    value = "enabled"
  }
  tags = var.tags
}

# Fargate and Fargate Spot capacity providers (R-5).
# The default strategy is plain Fargate. Services still use launch_type FARGATE
# for now, so nothing changes for them. Spot gets mixed into services later.
resource "aws_ecs_cluster_capacity_providers" "this" {
  cluster_name       = aws_ecs_cluster.this.name
  capacity_providers = ["FARGATE", "FARGATE_SPOT"]

  default_capacity_provider_strategy {
    capacity_provider = "FARGATE"
    base              = 1
    weight            = 1
  }
}

# Container Insights log group. AWS creates it by itself; Terraform now manages its retention (A4: 30 days).
resource "aws_cloudwatch_log_group" "container_insights" {
  name              = "/aws/ecs/containerinsights/${aws_ecs_cluster.this.name}/performance"
  retention_in_days = 30
  tags              = var.tags
}
