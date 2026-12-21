
output "vpc_id" {
  description = "ID of the HRMS VPC"
  value       = aws_vpc.main.id
}

output "vpc_cidr" {
  description = "CIDR block of the HRMS VPC"
  value       = aws_vpc.main.cidr_block
}

output "public_subnet_ids" {
  description = "Public subnet IDs in AZ 1a and 1b"
  value = {
    for key, subnet in aws_subnet.public : key => subnet.id
  }
}

output "app_subnet_ids" {
  description = "Private application subnet IDs in AZ 1a and 1b"
  value = {
    for key, subnet in aws_subnet.app : key => subnet.id
  }
}

output "data_subnet_ids" {
  description = "Private data subnet IDs in AZ 1a and 1b"
  value = {
    for key, subnet in aws_subnet.data : key => subnet.id
  }
}
