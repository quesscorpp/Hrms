# HRMS ElastiCache Redis Subnet Group

resource "aws_elasticache_subnet_group" "this" {
  name        = "${var.name}-subnets"
  description = "Private subnet group for HRMS Redis"

  subnet_ids = var.subnet_ids

  tags = local.redis_common_tags
}

# HRMS Redis Replication Group

resource "aws_elasticache_replication_group" "this" {
  replication_group_id = var.name

  description = "HRMS ${var.environment} Redis cluster"

  engine         = "redis"
  engine_version = var.engine_version
  node_type      = var.node_type
  port           = local.redis_port

  # Cluster configuration
  num_node_groups         = var.num_node_groups
  replicas_per_node_group = var.replicas_per_node_group

  parameter_group_name = var.parameter_group_name

  # High availability
  automatic_failover_enabled = var.automatic_failover_enabled
  multi_az_enabled           = var.multi_az_enabled

  # Encryption
  at_rest_encryption_enabled = true
  transit_encryption_enabled = true
  transit_encryption_mode    = "required"

  auth_token_wo         = var.auth_token_wo
  auth_token_wo_version = var.auth_token_wo_version

  kms_key_id = var.kms_key_id

  # Private networking
  subnet_group_name = aws_elasticache_subnet_group.this.name

  security_group_ids = local.redis_security_group_ids

  # Automatic backups
  snapshot_retention_limit = var.snapshot_retention_limit
  snapshot_window          = var.snapshot_window

  # Maintenance and deployment
  maintenance_window = var.maintenance_window
  apply_immediately  = false

  auto_minor_version_upgrade = true

  tags = local.redis_common_tags

}
