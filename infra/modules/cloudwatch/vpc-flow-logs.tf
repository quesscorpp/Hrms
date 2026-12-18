# IAM role assumed by VPC Flow Logs
data "aws_iam_policy_document" "vpc_flow_logs_assume_role" {
  statement {
    effect  = "Allow"
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["vpc-flow-logs.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = ["056816919054"]
    }

    # Retain the existing VPC Flow Log resource ARN pattern
    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:aws:ec2:ap-south-1:056816919054:vpc-flow-log/*"]
    }
  }
}

resource "aws_iam_role" "vpc_flow_logs" {
  name               = "hrms-${var.environment}-vpc-flow-logs-role"
  assume_role_policy = data.aws_iam_policy_document.vpc_flow_logs_assume_role.json

  tags = merge(var.tags, {
    Name = "hrms-${var.environment}-vpc-flow-logs-role"
  })
}

# Allow publishing only to the existing HRMS VPC Flow Logs group
data "aws_iam_policy_document" "vpc_flow_logs_publish" {
  statement {
    effect = "Allow"

    actions = [
      "logs:CreateLogStream",
      "logs:PutLogEvents",
      "logs:DescribeLogStreams"
    ]

    resources = [
      "${aws_cloudwatch_log_group.this["/aws/vpc/hrms-staging-flow-logs"].arn}:*"
    ]
  }
}

resource "aws_iam_role_policy" "vpc_flow_logs_publish" {
  name   = "hrms-${var.environment}-vpc-flow-logs-publish"
  role   = aws_iam_role.vpc_flow_logs.id
  policy = data.aws_iam_policy_document.vpc_flow_logs_publish.json
}

# Enable VPC Flow Logs
resource "aws_flow_log" "hrms_vpc" {
  log_destination      = aws_cloudwatch_log_group.this["/aws/vpc/hrms-staging-flow-logs"].arn
  log_destination_type = "cloud-watch-logs"
  traffic_type         = "ALL"
  vpc_id               = "vpc-007915f41852b52a9"
  iam_role_arn         = aws_iam_role.vpc_flow_logs.arn

  depends_on = [
    aws_iam_role_policy.vpc_flow_logs_publish
  ]

  tags = merge(var.tags, {
    Name = "hrms-${var.environment}-vpc-flow-logs"
  })
}
