# Read what the other environments created (their outputs, from their state files)
data "terraform_remote_state" "ecr" {
  backend = "s3"
  config = {
    bucket = "quesscorp-hrms-terraform-state-056816919054"
    key    = "staging/ecr/terraform.tfstate"
    region = "ap-south-1"
  }
}

data "terraform_remote_state" "secrets" {
  backend = "s3"
  config = {
    bucket = "quesscorp-hrms-terraform-state-056816919054"
    key    = "staging/secrets/terraform.tfstate"
    region = "ap-south-1"
  }
}

data "terraform_remote_state" "ecs_base" {
  backend = "s3"
  config = {
    bucket = "quesscorp-hrms-terraform-state-056816919054"
    key    = "staging/ecs-base/terraform.tfstate"
    region = "ap-south-1"
  }
}

# ALB outputs: the target groups the api and web services must register with
data "terraform_remote_state" "alb" {
  backend = "s3"
  config = {
    bucket = "quesscorp-hrms-terraform-state-056816919054"
    key    = "staging/alb/terraform.tfstate"
    region = "ap-south-1"
  }
}

# ecs-base outputs the cluster name only, so look up its ARN
data "aws_ecs_cluster" "this" {
  cluster_name = data.terraform_remote_state.ecs_base.outputs.cluster_name
}

# Sentry DSN secret, owned by Hemant. Reads metadata only (never the value).
data "aws_secretsmanager_secret" "sentry_dsn" {
  name = "hrms/staging/sentry-dsn"
}

# Initial admin password secret, created by Hemant. Reads metadata only (never the value).
data "aws_secretsmanager_secret" "initial_admin_password" {
  name = "hrms/staging/initial-admin-password"
}

locals {
  ecr_urls           = data.terraform_remote_state.ecr.outputs.repository_urls
  secret_arns        = data.terraform_remote_state.secrets.outputs.secret_arns
  execution_role_arn = data.terraform_remote_state.ecs_base.outputs.execution_role_arn
  task_role_arn      = data.terraform_remote_state.ecs_base.outputs.task_role_arn

  # The one public address of the app, read from the ALB stack. Never typed by hand.
  public_base_url = "http://${data.terraform_remote_state.alb.outputs.alb_dns_name}"

  # Plain settings for the API (the app refuses to start on ECS without the first three)
  api_environment = {
    APP_STORAGE_TYPE              = "s3"
    AWS_S3_BUCKET_NAME            = var.docs_bucket
    AWS_REGION                    = var.aws_region
    SENTRY_ENVIRONMENT            = "staging"
    JAVA_TOOL_OPTIONS             = "-XX:MaxRAMPercentage=70"
    PUBLIC_BASE_URL               = local.public_base_url
    AWS_SES_SENDER_EMAIL          = var.ses_sender_email
    APP_OTP_EMAIL_MODE            = var.otp_email_mode
    SPRING_JPA_HIBERNATE_DDL_AUTO = "validate"
    # Staging is plain HTTP, so the session cookie cannot be Secure. Remove at HTTPS.
    APP_COOKIE_SECURE = "false"
    # Swagger and api docs off (Naresh, 15 Dec). Applies to the api and the worker.
    SPRINGDOC_API_DOCS_ENABLED   = "false"
    SPRINGDOC_SWAGGER_UI_ENABLED = "false"
  }

  # Secret ARNs only, never values.
  app_secrets = {
    DB_URL      = local.secret_arns["db-url"]
    DB_USERNAME = local.secret_arns["db-username"]
    DB_PASSWORD = local.secret_arns["db-password"]
    JWT_SECRET  = local.secret_arns["jwt-secret"]
    REDIS_URL   = local.secret_arns["redis-url"]
    SENTRY_DSN  = data.aws_secretsmanager_secret.sentry_dsn.arn
  }
}

module "api" {
  source = "../../../modules/ecs-service"

  name               = "hrms-staging-api"
  container_name     = "api"
  cluster_arn        = data.aws_ecs_cluster.this.arn
  image              = "${local.ecr_urls["hrms-api"]}:${var.image_tag}"
  cpu                = var.api_cpu
  memory             = var.api_memory
  container_port     = 8080
  execution_role_arn = local.execution_role_arn
  task_role_arn      = var.api_task_role_arn != "" ? var.api_task_role_arn : local.task_role_arn
  subnet_ids         = var.private_subnet_ids
  security_group_ids = [var.ecs_security_group_id]
  desired_count      = var.api_desired_count
  target_group_arn   = data.terraform_remote_state.alb.outputs.api_target_group_arn
  environment        = merge(local.api_environment, { QUEUE_WORKER_ENABLED = "false", INITIAL_ADMIN_EMAIL = var.initial_admin_email })
  secrets            = merge(local.app_secrets, { INITIAL_ADMIN_PASSWORD = data.aws_secretsmanager_secret.initial_admin_password.arn })
  log_group_name     = var.log_group_api

  cpu_architecture           = "ARM64"
  capacity_provider_strategy = [{ capacity_provider = "FARGATE", weight = 1, base = 1 }]
}

module "web" {
  source = "../../../modules/ecs-service"

  name               = "hrms-staging-web"
  container_name     = "web"
  cluster_arn        = data.aws_ecs_cluster.this.arn
  image              = "${local.ecr_urls["hrms-web"]}:${var.image_tag}"
  cpu                = var.web_cpu
  memory             = var.web_memory
  container_port     = 3000
  execution_role_arn = local.execution_role_arn
  task_role_arn      = var.web_task_role_arn != "" ? var.web_task_role_arn : local.task_role_arn
  subnet_ids         = var.private_subnet_ids
  security_group_ids = [var.ecs_security_group_id]
  desired_count      = var.web_desired_count
  target_group_arn   = data.terraform_remote_state.alb.outputs.web_target_group_arn
  log_group_name     = var.log_group_web

  cpu_architecture           = "ARM64"
  capacity_provider_strategy = [{ capacity_provider = "FARGATE", weight = 1, base = 1 }]
}

# Worker: same image as the API (Naresh confirmed). QUEUE_WORKER_ENABLED=true turns the queue worker on.
# Keep desired_count 0 (the 23:30 job runs inside the API and would run twice).
module "worker" {
  source = "../../../modules/ecs-service"

  name               = "hrms-staging-worker"
  container_name     = "worker"
  cluster_arn        = data.aws_ecs_cluster.this.arn
  image              = "${local.ecr_urls["hrms-api"]}:${var.image_tag}"
  cpu                = var.worker_cpu
  memory             = var.worker_memory
  execution_role_arn = local.execution_role_arn
  task_role_arn      = var.worker_task_role_arn != "" ? var.worker_task_role_arn : local.task_role_arn
  subnet_ids         = var.private_subnet_ids
  security_group_ids = [var.ecs_security_group_id]
  desired_count      = var.worker_desired_count
  environment        = merge(local.api_environment, { QUEUE_WORKER_ENABLED = "true", FLYWAY_ENABLED = "false" })
  secrets            = local.app_secrets
  log_group_name     = var.log_group_worker

  cpu_architecture           = "ARM64"
  capacity_provider_strategy = [{ capacity_provider = "FARGATE", weight = 1, base = 1 }]
}

