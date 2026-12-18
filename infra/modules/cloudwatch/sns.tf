
resource "aws_sns_topic" "alerts" {
  name = "hrms-${var.environment}-alerts"

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-alerts"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}
