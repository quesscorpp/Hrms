
# =====================================================
# INTERNET GATEWAY
# =====================================================

resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name        = "hrms-${var.environment}-igw"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# =====================================================
# NAT GATEWAY 1 - PUBLIC-A
# =====================================================

resource "aws_eip" "nat" {
  domain = "vpc"

  tags = {
    Name        = "hrms-${var.environment}-nat-eip-a"
    Environment = var.environment
    Project     = "HRMS"
  }
}

resource "aws_nat_gateway" "main" {
  allocation_id = aws_eip.nat.id
  subnet_id     = aws_subnet.public["public-a"].id

  depends_on = [
    aws_internet_gateway.main
  ]

  tags = {
    Name        = "hrms-${var.environment}-nat-a"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# =====================================================
# NAT GATEWAY 2 - PUBLIC-B
# Created only when single_nat = false
# =====================================================

resource "aws_eip" "nat_b" {
  count = var.single_nat ? 0 : 1

  domain = "vpc"

  tags = {
    Name        = "hrms-${var.environment}-nat-eip-b"
    Environment = var.environment
    Project     = "HRMS"
  }
}

resource "aws_nat_gateway" "b" {
  count = var.single_nat ? 0 : 1

  allocation_id = aws_eip.nat_b[0].id
  subnet_id     = aws_subnet.public["public-b"].id

  depends_on = [
    aws_internet_gateway.main
  ]

  tags = {
    Name        = "hrms-${var.environment}-nat-b"
    Environment = var.environment
    Project     = "HRMS"
  }
}

# =====================================================
# PUBLIC ROUTE TABLE
# =====================================================

resource "aws_route_table" "public" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name        = "hrms-${var.environment}-public-rt"
    Environment = var.environment
    Project     = "HRMS"
  }
}

resource "aws_route" "public_internet" {
  route_table_id         = aws_route_table.public.id
  destination_cidr_block = "0.0.0.0/0"
  gateway_id             = aws_internet_gateway.main.id
}

resource "aws_route_table_association" "public" {
  for_each = local.public_subnets

  subnet_id      = aws_subnet.public[each.key].id
  route_table_id = aws_route_table.public.id
}

# =====================================================
# PRIVATE APP ROUTE TABLES
# =====================================================

resource "aws_route_table" "app" {
  for_each = local.app_subnets

  vpc_id = aws_vpc.main.id

  tags = {
    Name        = "hrms-${var.environment}-${each.key}-app-rt"
    Environment = var.environment
    Project     = "HRMS"
  }
}

resource "aws_route" "app_nat" {
  for_each = local.app_subnets

  route_table_id         = aws_route_table.app[each.key].id
  destination_cidr_block = "0.0.0.0/0"

  nat_gateway_id = (
    var.single_nat || each.key == "app-a"
    ? aws_nat_gateway.main.id
    : aws_nat_gateway.b[0].id
  )
}

resource "aws_route_table_association" "app" {
  for_each = local.app_subnets

  subnet_id      = aws_subnet.app[each.key].id
  route_table_id = aws_route_table.app[each.key].id
}

# =====================================================
# PRIVATE DATA ROUTE TABLE
# No Internet Route
# =====================================================

resource "aws_route_table" "data" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name        = "hrms-${var.environment}-data-rt"
    Environment = var.environment
    Project     = "HRMS"
  }
}

resource "aws_route_table_association" "data" {
  for_each = local.data_subnets

  subnet_id      = aws_subnet.data[each.key].id
  route_table_id = aws_route_table.data.id
}
