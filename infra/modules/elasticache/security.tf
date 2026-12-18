
locals {
  redis_port = var.port

  # Use the Redis security group created in the root Terraform configuration.
  redis_security_group_ids = var.security_group_ids

  redis_common_tags = merge(var.tags, {
    Project = "HRMS"
    Env     = var.environment
    Owner   = "HRMS"
    Service = "ElastiCache"
  })
}
