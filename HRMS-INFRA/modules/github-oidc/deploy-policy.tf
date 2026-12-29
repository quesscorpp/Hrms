
# ==========================================
# HRMS STAGING DEPLOYMENT IAM POLICY
# ==========================================

# 1. CREATE DEPLOYMENT POLICY

resource "aws_iam_policy" "github_deploy" {
  name        = "hrms-staging-deploy-policy"
  description = "Allow GitHub Actions to push images to ECR and deploy HRMS to ECS"

  policy = jsonencode({

    Version = "2012-10-17"

    Statement = [

      # --------------------------------------
      # ECR LOGIN
      # --------------------------------------

      {
        Effect = "Allow"

        Action = [
          "ecr:GetAuthorizationToken"
        ]

        Resource = "*"
      },

      # --------------------------------------
      # ECR IMAGE PUSH + BUILDX READ
      # --------------------------------------

      {
        Effect = "Allow"

        Action = [
          "ecr:BatchCheckLayerAvailability",
          "ecr:CompleteLayerUpload",
          "ecr:InitiateLayerUpload",
          "ecr:UploadLayerPart",
          "ecr:PutImage",
          "ecr:BatchGetImage",
          "ecr:GetDownloadUrlForLayer",
          "ecr:DescribeImages"
        ]

        Resource = [
          "arn:aws:ecr:ap-south-1:056816919054:repository/hrms-api",
          "arn:aws:ecr:ap-south-1:056816919054:repository/hrms-web"
        ]
      },

      # --------------------------------------
      # ECS DEPLOYMENT
      # --------------------------------------

      {
        Effect = "Allow"

        Action = [
          "ecs:RegisterTaskDefinition",
          "ecs:DescribeTaskDefinition"
        ]

        Resource = "*"
      },

      {
        Effect = "Allow"

        Action = [
          "ecs:DescribeClusters"
        ]

        Resource = [
          "arn:aws:ecs:ap-south-1:056816919054:cluster/hrms-staging"
        ]
      },

      {
        Effect = "Allow"

        Action = [
          "ecs:DescribeServices",
          "ecs:UpdateService"
        ]

        Resource = [
          "arn:aws:ecs:ap-south-1:056816919054:service/hrms-staging/*"
        ]
      },

      # --------------------------------------
      # IAM PASS ROLE
      # --------------------------------------

      {
        Effect = "Allow"

        Action = [
          "iam:PassRole"
        ]

        Resource = [
          "arn:aws:iam::056816919054:role/hrms-staging-ecs-execution",
          "arn:aws:iam::056816919054:role/hrms-staging-ecs-task",
          "arn:aws:iam::056816919054:role/hrms-staging-api-task",
          "arn:aws:iam::056816919054:role/hrms-staging-web-task",
          "arn:aws:iam::056816919054:role/hrms-staging-worker-task"
        ]

        Condition = {
          StringEquals = {
            "iam:PassedToService" = "ecs-tasks.amazonaws.com"
          }
        }
      }
    ]
  })

  tags = {
    Name        = "hrms-staging-deploy-policy"
    Environment = "staging"
    Project     = "HRMS"
  }
}


# ==========================================
# 2. ATTACH POLICY TO GITHUB DEPLOY ROLE
# ==========================================

resource "aws_iam_role_policy_attachment" "github_deploy" {
  role       = aws_iam_role.github_deploy.name
  policy_arn = aws_iam_policy.github_deploy.arn
}
