
data "aws_caller_identity" "current" {}

data "aws_region" "current" {}

# IAM Role for VPC Flow Logs
resource "aws_iam_role" "vpc_flow_logs" {
  name = "hrms-${var.environment}-vpc-flow-logs-role"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"

    Statement = [
      {
        Effect = "Allow"

        Principal = {
          Service = "vpc-flow-logs.amazonaws.com"
        }

        Action = "sts:AssumeRole"

        Condition = {
          StringEquals = {
            "aws:SourceAccount" = data.aws_caller_identity.current.account_id
          }

          ArnLike = {
            "aws:SourceArn" = "arn:aws:ec2:${data.aws_region.current.region}:${data.aws_caller_identity.current.account_id}:vpc-flow-log/*"
          }
        }
      }
    ]
  })

  tags = {
    Name        = "hrms-${var.environment}-vpc-flow-logs-role"
    Environment = var.environment
    Project     = "HRMS"
    Owner       = "QuessCorp"
    ManagedBy   = "Terraform"
  }
}

# IAM Policy for CloudWatch Logs
resource "aws_iam_role_policy" "vpc_flow_logs" {
  name = "hrms-${var.environment}-vpc-flow-logs-publish"
  role = aws_iam_role.vpc_flow_logs.id

  policy = jsonencode({
    Version = "2012-10-17"

    Statement = [
      {
        Effect = "Allow"

        Action = [
          "logs:CreateLogStream",
          "logs:PutLogEvents",
          "logs:DescribeLogStreams"
        ]

        Resource = var.flow_logs_log_group_arn
      }
    ]
  })
}

# VPC Flow Logs Configuration
resource "aws_flow_log" "main" {
  vpc_id               = aws_vpc.main.id
  traffic_type         = "ALL"
  log_destination      = trimsuffix(var.flow_logs_log_group_arn, ":*")
  log_destination_type = "cloud-watch-logs"
  iam_role_arn         = aws_iam_role.vpc_flow_logs.arn

  tags = {
    Name        = "hrms-${var.environment}-vpc-flow-logs"
    Environment = var.environment
    Project     = "HRMS"
    Owner       = "QuessCorp"
    ManagedBy   = "Terraform"
  }
}
