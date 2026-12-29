
# J-8: Central ALB DNS definition
locals {
  alb_dns_name = "hrms-staging-alb-2144611442.ap-south-1.elb.amazonaws.com"
}

module "vpc" {
  source = "../../modules/vpc"

  vpc_cidr    = "10.0.0.0/16"
  environment = "staging"

  flow_logs_log_group_arn = "arn:aws:logs:ap-south-1:056816919054:log-group:/aws/vpc/hrms-staging-flow-logs:*"

  single_nat = true

  # J-8: Temporarily allow all IPv4 addresses for ALB HTTP access
  alb_tester_ips     = ["0.0.0.0/0"]
  https_tester_cidrs = var.https_tester_cidrs
}

module "github_oidc" {
  source = "../../modules/github-oidc"
}

module "cloudfront" {
  count  = var.edge_mode == "cloudfront" ? 1 : 0
  source = "../../modules/cloudfront"

  environment = "staging"

  # ALB Origin
  alb_domain_name = local.alb_dns_name

  # Custom headers disabled in ALB mode
  alb_custom_header_name  = null
  alb_custom_header_value = null

  # S3 Static Origin with existing OAC
  s3_bucket_name              = "quesscorp-hrms-static-staging-056816919054"
  s3_origin_access_control_id = aws_cloudfront_origin_access_control.s3.id

  # Existing CloudFront WAF
  waf_web_acl_arn = "arn:aws:wafv2:us-east-1:056816919054:global/webacl/hrms-staging-waf/4f64bf21-7acf-4938-9c65-1972549ac687"
}

# J-6: Separate ECS Task IAM Roles
module "ecs_task_roles" {
  source = "../../modules/ecs-task-roles"

  documents_bucket_arn = "arn:aws:s3:::quesscorp-hrms-docs-staging-056816919054"

  documents_kms_key_arn = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"
}

# Preserve existing CloudFront S3 OAC independently of edge_mode
resource "aws_cloudfront_origin_access_control" "s3" {
  name                              = "hrms-staging-s3-oac"
  description                       = "OAC for HRMS staging static S3 bucket"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

# Move the existing OAC state without recreating or deleting it
moved {
  from = module.cloudfront.aws_cloudfront_origin_access_control.s3
  to   = aws_cloudfront_origin_access_control.s3
}
