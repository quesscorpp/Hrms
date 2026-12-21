
# =====================================================
# S3 GATEWAY VPC ENDPOINT
# =====================================================

resource "aws_vpc_endpoint" "s3" {
  vpc_id            = aws_vpc.main.id
  service_name      = "com.amazonaws.ap-south-1.s3"
  vpc_endpoint_type = "Gateway"

  # Attach to private App A, App B and Data route tables
  route_table_ids = concat(
    [for rt in aws_route_table.app : rt.id],
    [aws_route_table.data.id]
  )

  tags = {
    Name        = "hrms-${var.environment}-s3-endpoint"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# =====================================================
# INTERFACE ENDPOINT SECURITY GROUP
# =====================================================

resource "aws_security_group" "vpc_endpoints" {
  name        = "hrms-${var.environment}-sg-vpc-endpoints"
  description = "Allow HTTPS from ECS to VPC endpoints"
  vpc_id      = aws_vpc.main.id

  ingress {
    description     = "HTTPS from ECS Security Group"
    from_port       = 443
    to_port         = 443
    protocol        = "tcp"
    security_groups = [aws_security_group.ecs_app.id]
  }

  # Endpoints only need inbound HTTPS.
  egress = []

  tags = {
    Name        = "hrms-${var.environment}-sg-vpc-endpoints"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# =====================================================
# INTERFACE VPC ENDPOINTS
# =====================================================

resource "aws_vpc_endpoint" "interface" {
  for_each = toset([
    "ecr.api",
    "ecr.dkr",
    "logs",
    "secretsmanager",
    "kms",
    "ssm"
  ])

  vpc_id             = aws_vpc.main.id
  service_name       = "com.amazonaws.ap-south-1.${each.key}"
  vpc_endpoint_type  = "Interface"

  subnet_ids = [
    aws_subnet.app["app-a"].id,
    aws_subnet.app["app-b"].id
  ]

  security_group_ids  = [aws_security_group.vpc_endpoints.id]
  private_dns_enabled = true

  tags = {
    Name        = "hrms-${var.environment}-${replace(each.key, ".", "-")}-endpoint"
    Environment = var.environment
    Project     = "HRMS"
  }
}
