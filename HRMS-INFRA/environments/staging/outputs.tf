
output "vpc_id" {
  description = "ID of the HRMS staging VPC"
  value       = module.vpc.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnet IDs"
  value       = module.vpc.public_subnet_ids
}

output "app_subnet_ids" {
  description = "Private application subnet IDs"
  value       = module.vpc.app_subnet_ids
}

output "data_subnet_ids" {
  description = "Private data subnet IDs"
  value       = module.vpc.data_subnet_ids
}

# J-8: Single public application URL
output "public_base_url" {
  description = "Public HRMS staging URL through the ALB"
  value       = "http://${local.alb_dns_name}"
}
