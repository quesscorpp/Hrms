
locals {
  public_subnets = {
    public-a = {
      cidr = "10.0.1.0/24"
      az   = "ap-south-1a"
    }
    public-b = {
      cidr = "10.0.2.0/24"
      az   = "ap-south-1b"
    }
  }

  app_subnets = {
    app-a = {
      cidr = "10.0.10.0/24"
      az   = "ap-south-1a"
    }
    app-b = {
      cidr = "10.0.11.0/24"
      az   = "ap-south-1b"
    }
  }

  data_subnets = {
    data-a = {
      cidr = "10.0.20.0/24"
      az   = "ap-south-1a"
    }
    data-b = {
      cidr = "10.0.21.0/24"
      az   = "ap-south-1b"
    }
  }
}

resource "aws_subnet" "public" {
  for_each = local.public_subnets

  vpc_id                  = aws_vpc.main.id
  cidr_block              = each.value.cidr
  availability_zone       = each.value.az
  map_public_ip_on_launch = true

  tags = {
    Name        = "hrms-${var.environment}-${each.key}"
    Environment = var.environment
    Tier        = "Public"
    Project     = "HRMS"
  }
}

resource "aws_subnet" "app" {
  for_each = local.app_subnets

  vpc_id            = aws_vpc.main.id
  cidr_block        = each.value.cidr
  availability_zone = each.value.az

  tags = {
    Name        = "hrms-${var.environment}-${each.key}"
    Environment = var.environment
    Tier        = "Private-App"
    Project     = "HRMS"
  }
}

resource "aws_subnet" "data" {
  for_each = local.data_subnets

  vpc_id            = aws_vpc.main.id
  cidr_block        = each.value.cidr
  availability_zone = each.value.az

  tags = {
    Name        = "hrms-${var.environment}-${each.key}"
    Environment = var.environment
    Tier        = "Private-Data"
    Project     = "HRMS"
  }
}
