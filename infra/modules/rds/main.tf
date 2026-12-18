# HRMS PostgreSQL RDS Parameter Group
resource "aws_db_parameter_group" "hrms_postgres" {
  name        = "${var.db_identifier}-postgres-params"
  family      = var.parameter_group_family
  description = "HRMS PostgreSQL parameter group with SSL enforced"

  parameter {
    name         = "rds.force_ssl"
    value        = "1"
    apply_method = "pending-reboot"
  }

  tags = {
    Name        = "hrms-postgres-params"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  }
}

# HRMS PostgreSQL RDS Instance
resource "aws_db_instance" "hrms_postgres" {
  identifier = var.db_identifier
  engine     = "postgres"

  # Pin the engine version so the parameter group family matches it
  engine_version = var.engine_version

  db_name  = var.db_name
  username = var.db_username

  # AWS Secrets Manager password management
  manage_master_user_password = true

  # Instance and storage configuration
  instance_class        = var.db_instance_class
  allocated_storage     = 20
  max_allocated_storage = 100
  storage_type          = "gp3"
  storage_encrypted     = true
  kms_key_id            = var.kms_key_id

  # Availability configuration
  availability_zone = var.multi_az ? null : var.db_availability_zone
  multi_az          = var.multi_az

  # Automated backups
  backup_retention_period = 7

  # Security configuration
  deletion_protection = var.deletion_protection
  skip_final_snapshot = false

  final_snapshot_identifier = var.final_snapshot_identifier

  publicly_accessible = false

  # Network configuration
  db_subnet_group_name   = var.db_subnet_group_name
  vpc_security_group_ids = var.vpc_security_group_ids

  # Enforce SSL through the custom parameter group
  parameter_group_name = aws_db_parameter_group.hrms_postgres.name

  # Optional snapshot restore
  snapshot_identifier = var.snapshot_id

  # Resource tags
  tags = {
    Name        = "hrms-postgres"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  }
}