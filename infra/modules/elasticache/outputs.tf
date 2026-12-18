# Redis primary endpoint
output "redis_endpoint" {
  description = "Redis primary endpoint"
  value       = aws_elasticache_replication_group.this.primary_endpoint_address
}

# Redis reader endpoint
output "redis_reader_endpoint" {
  description = "Redis reader endpoint"
  value       = aws_elasticache_replication_group.this.reader_endpoint_address
}

# Redis connection port
output "redis_port" {
  description = "Redis connection port"
  value       = aws_elasticache_replication_group.this.port
}

# Redis replication group ID
output "redis_replication_group_id" {
  description = "Redis replication group ID"
  value       = aws_elasticache_replication_group.this.id
}

# Redis subnet group name
output "redis_subnet_group_name" {
  description = "Redis subnet group name"
  value       = aws_elasticache_subnet_group.this.name
}
