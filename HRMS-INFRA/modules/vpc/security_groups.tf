
# ==========================================
#         HRMS SECURITY GROUPS
# ==========================================

# 1. ALB PUBLIC SECURITY GROUP
resource "aws_security_group" "alb_public" {
  name        = "hrms-${var.environment}-sg-alb-public"
  description = "Public ALB Security Group"
  vpc_id      = aws_vpc.main.id

  # Egress rules managed separately below

  tags = {
    Name        = "hrms-${var.environment}-sg-alb-public"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# J-8: ALB HTTP INGRESS - ALL ALLOWED IPv4 ADDRESSES
resource "aws_vpc_security_group_ingress_rule" "alb_http" {
  security_group_id = aws_security_group.alb_public.id
  description       = "J-8: Allow HTTP from all IPv4 addresses temporarily"
  cidr_ipv4         = "0.0.0.0/0"
  from_port         = 80
  to_port           = 80
  ip_protocol       = "tcp"
}

# ALB HTTP INGRESS - RAHUL TESTER
resource "aws_vpc_security_group_ingress_rule" "alb_http_rahul" {
  security_group_id = aws_security_group.alb_public.id
  description       = "Allow HTTP from Rahul tester IP"
  cidr_ipv4         = var.https_tester_cidrs[1]
  from_port         = 80
  to_port           = 80
  ip_protocol       = "tcp"
}

# ALB INGRESS - HTTPS 443 FROM TESTER IPs
resource "aws_vpc_security_group_ingress_rule" "alb_https" {
  security_group_id = aws_security_group.alb_public.id
  description       = "Allow HTTPS from Naresh tester IP"
  cidr_ipv4         = var.https_tester_cidrs[0]
  from_port         = 443
  to_port           = 443
  ip_protocol       = "tcp"
}

resource "aws_vpc_security_group_ingress_rule" "alb_https_rahul" {
  security_group_id = aws_security_group.alb_public.id
  description       = "Allow HTTPS from Rahul tester IP"
  cidr_ipv4         = var.https_tester_cidrs[1]
  from_port         = 443
  to_port           = 443
  ip_protocol       = "tcp"
}

# ALB EGRESS - ECS FRONTEND 3000
resource "aws_vpc_security_group_egress_rule" "alb_to_ecs_3000" {
  security_group_id            = aws_security_group.alb_public.id
  description                  = "Allow ALB traffic to ECS frontend"
  referenced_security_group_id = aws_security_group.ecs_app.id
  from_port                    = 3000
  to_port                      = 3000
  ip_protocol                  = "tcp"
}

# ALB EGRESS - ECS BACKEND 8080
resource "aws_vpc_security_group_egress_rule" "alb_to_ecs_8080" {
  security_group_id            = aws_security_group.alb_public.id
  description                  = "Allow ALB traffic to ECS backend"
  referenced_security_group_id = aws_security_group.ecs_app.id
  from_port                    = 8080
  to_port                      = 8080
  ip_protocol                  = "tcp"
}

# 2. ECS APPLICATION SECURITY GROUP
resource "aws_security_group" "ecs_app" {
  name        = "hrms-${var.environment}-sg-ecs-app"
  description = "Private ECS Application Security Group"
  vpc_id      = aws_vpc.main.id

  # Egress rules managed separately below

  tags = {
    Name        = "hrms-${var.environment}-sg-ecs-app"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# ECS INGRESS - PORT 3000 ONLY FROM ALB
resource "aws_vpc_security_group_ingress_rule" "ecs_3000_from_alb" {
  security_group_id            = aws_security_group.ecs_app.id
  description                  = "Allow frontend traffic only from ALB"
  referenced_security_group_id = aws_security_group.alb_public.id
  from_port                    = 3000
  to_port                      = 3000
  ip_protocol                  = "tcp"
}

# ECS INGRESS - PORT 8080 ONLY FROM ALB
resource "aws_vpc_security_group_ingress_rule" "ecs_8080_from_alb" {
  security_group_id            = aws_security_group.ecs_app.id
  description                  = "Allow backend traffic only from ALB"
  referenced_security_group_id = aws_security_group.alb_public.id
  from_port                    = 8080
  to_port                      = 8080
  ip_protocol                  = "tcp"
}

# ECS EGRESS - RDS POSTGRESQL 5432
resource "aws_vpc_security_group_egress_rule" "ecs_to_rds" {
  security_group_id            = aws_security_group.ecs_app.id
  description                  = "Allow PostgreSQL traffic to RDS"
  referenced_security_group_id = aws_security_group.rds_private.id
  from_port                    = 5432
  to_port                      = 5432
  ip_protocol                  = "tcp"
}

# ECS EGRESS - REDIS 6379
resource "aws_vpc_security_group_egress_rule" "ecs_to_redis" {
  security_group_id            = aws_security_group.ecs_app.id
  description                  = "Allow Redis traffic"
  referenced_security_group_id = aws_security_group.redis_private.id
  from_port                    = 6379
  to_port                      = 6379
  ip_protocol                  = "tcp"
}

# ECS EGRESS - HTTPS 443
resource "aws_vpc_security_group_egress_rule" "ecs_https_outbound" {
  security_group_id = aws_security_group.ecs_app.id
  description       = "Allow HTTPS outbound for ECR image pulls and AWS services"
  cidr_ipv4         = "0.0.0.0/0"
  from_port         = 443
  to_port           = 443
  ip_protocol       = "tcp"
}

# 3. RDS PRIVATE SECURITY GROUP
resource "aws_security_group" "rds_private" {
  name        = "hrms-${var.environment}-sg-rds-private"
  description = "Private PostgreSQL RDS Security Group"
  vpc_id      = aws_vpc.main.id

  egress = []

  tags = {
    Name        = "hrms-${var.environment}-sg-rds-private"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# RDS INGRESS - ONLY ECS ON PORT 5432
resource "aws_vpc_security_group_ingress_rule" "rds_from_ecs" {
  security_group_id            = aws_security_group.rds_private.id
  description                  = "Allow PostgreSQL only from ECS"
  referenced_security_group_id = aws_security_group.ecs_app.id
  from_port                    = 5432
  to_port                      = 5432
  ip_protocol                  = "tcp"
}

# 4. REDIS PRIVATE SECURITY GROUP
resource "aws_security_group" "redis_private" {
  name        = "hrms-${var.environment}-sg-redis-private"
  description = "Private Redis Security Group"
  vpc_id      = aws_vpc.main.id

  egress = []

  tags = {
    Name        = "hrms-${var.environment}-sg-redis-private"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# REDIS INGRESS - ONLY ECS ON PORT 6379
resource "aws_vpc_security_group_ingress_rule" "redis_from_ecs" {
  security_group_id            = aws_security_group.redis_private.id
  description                  = "Allow Redis only from ECS"
  referenced_security_group_id = aws_security_group.ecs_app.id
  from_port                    = 6379
  to_port                      = 6379
  ip_protocol                  = "tcp"
}
