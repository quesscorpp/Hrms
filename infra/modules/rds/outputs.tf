# HRMS PostgreSQL RDS Outputs

output "db_endpoint" {
  description = "RDS PostgreSQL endpoint"
  value       = aws_db_instance.hrms_postgres.endpoint
}

output "db_address" {
  description = "RDS database address"
  value       = aws_db_instance.hrms_postgres.address
}

output "db_port" {
  description = "PostgreSQL port"
  value       = aws_db_instance.hrms_postgres.port
}

output "db_identifier" {
  description = "RDS database identifier"
  value       = aws_db_instance.hrms_postgres.identifier
}