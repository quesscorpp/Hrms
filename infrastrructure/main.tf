terraform {
  required_version = ">= 1.5.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = ">= 5.0, < 7.0"
    }
  }
}

# AWS PROVIDERS

# Primary region: Mumbai
provider "aws" {
  region = var.aws_region
}

# Disaster recovery region: Singapore
provider "aws" {
  alias  = "destination"
  region = "ap-southeast-1"
}

# CloudFront WAF logging region: US East (N. Virginia)
provider "aws" {
  alias  = "useast1"
  region = "us-east-1"
}

# EXISTING HRMS NETWORK DATA SOURCES

data "aws_vpc" "hrms" {
  id = "vpc-007915f41852b52a9"
}

data "aws_security_group" "ecs_app" {
  id = "sg-0cd4bd6dcbb537fd0"
}

data "aws_security_group" "rds" {
  id = "sg-0595187e6b2af5cfe"
}

data "aws_security_group" "redis" {
  id = "sg-08f71468b11de9ca4"
}

data "aws_subnet" "data" {
  for_each = toset(var.db_subnet_ids)
  id       = each.value
}

# EXISTING RDS DATA SOURCE

data "aws_db_instance" "hrms_postgres" {
  db_instance_identifier = var.db_identifier
}

# LOCALS

locals {
  hrms_private_subnet_ids = [
    for subnet in data.aws_subnet.data : subnet.id
  ]

  hrms_private_subnet_azs = distinct([
    for subnet in data.aws_subnet.data :
    subnet.availability_zone
  ])

  is_production = var.environment == "production"
}

# RDS POSTGRESQL SUBNET GROUP

resource "aws_db_subnet_group" "hrms" {
  name        = "hrms-staging-db-subnet-group"
  description = "Private subnet group for HRMS PostgreSQL"

  subnet_ids = local.hrms_private_subnet_ids

  tags = {
    Name        = "hrms-staging-db-subnet-group"
    Project     = "HRMS"
    Environment = var.environment
    ManagedBy   = "Terraform"
  }

  lifecycle {
    precondition {
      condition = (
        alltrue([
          for subnet in data.aws_subnet.data :
          subnet.vpc_id == data.aws_vpc.hrms.id
        ])
        &&
        length(local.hrms_private_subnet_azs) >= 2
      )

      error_message = "All database subnets must belong to the approved HRMS VPC and span at least two Availability Zones."
    }
  }
}

# HRMS RDS POSTGRESQL MODULE

module "rds" {
  source = "./modules/rds"

  engine_version         = var.db_engine_version
  parameter_group_family = var.db_parameter_group_family

  db_identifier     = var.db_identifier
  db_name           = var.db_name
  db_username       = var.db_username
  db_instance_class = var.db_instance_class

  kms_key_id = "arn:aws:kms:ap-south-1:056816919054:key/082be4fb-2d2d-46b3-8cff-4609b661cec9"

  db_subnet_group_name   = aws_db_subnet_group.hrms.name
  vpc_security_group_ids = [data.aws_security_group.rds.id]

  environment = var.environment

  multi_az            = local.is_production
  deletion_protection = local.is_production

  db_availability_zone = local.is_production ? null : "ap-south-1a"

  final_snapshot_identifier = var.final_snapshot_identifier
  snapshot_id               = var.snapshot_id
}

# HRMS ELASTICACHE REDIS MODULE

module "elasticache" {
  source = "./modules/elasticache"

  auth_token_wo         = var.redis_auth_token
  auth_token_wo_version = var.redis_auth_token_version

  name        = var.redis_name
  environment = var.environment

  subnet_ids = local.hrms_private_subnet_ids

  security_group_ids = [
    data.aws_security_group.redis.id
  ]

  node_type      = var.redis_node_type
  engine_version = var.redis_engine_version

  kms_key_id = "arn:aws:kms:ap-south-1:056816919054:key/65519d52-e4b2-4d95-80c8-0efbab7e6fa8"

  num_node_groups = 1

  replicas_per_node_group = local.is_production ? 1 : 0

  automatic_failover_enabled = local.is_production
  multi_az_enabled           = local.is_production

  port                     = 6379
  snapshot_retention_limit = 1

  tags = {
    Project     = "HRMS"
    Environment = var.environment
    Owner       = "Hemant"
  }
}

# HRMS CLOUDWATCH MODULE

module "cloudwatch" {
  source = "./modules/cloudwatch"

  environment            = var.environment
  db_instance_identifier = var.db_identifier

  log_group_names = var.cloudwatch_log_group_names
  retention_days  = 30
  kms_key_arn     = var.cloudwatch_logs_kms_key_arn

  alb_arn_suffix   = "app/hrms-staging-alb/f11cbde73d164d40"
  ecs_cluster_name = "hrms-staging"

  ecs_service_names = [
    "hrms-staging-api",
    "hrms-staging-web",
    "hrms-staging-worker"
  ]

  redis_cache_cluster_id = "hrms-redis-staging-001"
  redis_cache_node_id    = "0001"

  alb_5xx_error_rate_threshold = 2
  rds_cpu_threshold            = 80
  ecs_cpu_threshold            = 80
  ecs_memory_threshold         = 80
  redis_memory_threshold       = 75

  alarm_evaluation_periods = 10
  alarm_period_seconds     = 60

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
    Owner       = "QuessCorp"
  }
}

# HRMS AWS BACKUP AND DISASTER RECOVERY MODULE

module "backup" {
  source = "./modules/backup"

  providers = {
    aws             = aws
    aws.destination = aws.destination
  }

  environment = var.environment

  rds_arn         = data.aws_db_instance.hrms_postgres.db_instance_arn
  rds_kms_key_arn = data.aws_db_instance.hrms_postgres.kms_key_id
}

# HRMS TEST CLOUDFRONT WAF LOG GROUP

resource "aws_cloudwatch_log_group" "waf_test" {
  provider = aws.useast1

  name              = "aws-waf-logs-hrms-test"
  retention_in_days = 30

  tags = {
    Name        = "aws-waf-logs-hrms-test"
    Project     = "HRMS"
    Environment = var.environment
    ManagedBy   = "Terraform"
    Owner       = "QuessCorp"
  }
}

# HRMS SENTRY SECRET

module "sentry" {
  source = "./modules/sentry"

  environment = var.environment
}

# HRMS CLOUDTRAIL

module "cloudtrail" {
  source = "./modules/cloudtrail"

  trail_name       = "hrms-staging-cloudtrail"
  logs_bucket_name = var.logs_bucket_name

  kms_key_arn = "arn:aws:kms:ap-south-1:056816919054:key/a12430ff-c22a-4af4-a016-7ca3d9e710ee"

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
  }
}

# HRMS GUARDDUTY

module "guardduty" {
  source = "./modules/guardduty"

  finding_publishing_frequency = "FIFTEEN_MINUTES"

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
  }
}

# HRMS SECURITY ALERTS

module "security_alerts" {
  source = "./modules/security-alerts"

  sns_topic_arn = "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
  }
}

# AWS CONFIG - HRMS SECURITY AND COMPLIANCE MONITORING

module "aws_config" {
  source           = "./modules/aws-config"
  logs_bucket_name = var.logs_bucket_name
  kms_key_arn      = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
  }
}

# AWS SECURITY HUB - HRMS SECURITY POSTURE MONITORING

module "security_hub" {
  source = "./modules/security-hub"
}

# ROOT OUTPUT - SECURITY HUB ARN

output "security_hub_arn" {
  description = "ARN of the HRMS Security Hub account"
  value       = module.security_hub.security_hub_arn
}

