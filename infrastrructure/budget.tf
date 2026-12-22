# HRMS staging monthly cost budget
resource "aws_budgets_budget" "hrms_staging_monthly" {
  provider     = aws.useast1
  name         = "hrms-staging-monthly-budget"
  budget_type  = "COST"
  limit_amount = "50"
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  # Alert at 50% of the monthly budget
  notification {
    comparison_operator = "GREATER_THAN"
    threshold           = 50
    threshold_type      = "PERCENTAGE"
    notification_type   = "ACTUAL"
    subscriber_sns_topic_arns = [
      "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"
    ]
  }

  # Alert at 80% of the monthly budget
  notification {
    comparison_operator = "GREATER_THAN"
    threshold           = 80
    threshold_type      = "PERCENTAGE"
    notification_type   = "ACTUAL"
    subscriber_sns_topic_arns = [
      "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"
    ]
  }

  # Alert at 100% of the monthly budget
  notification {
    comparison_operator = "GREATER_THAN"
    threshold           = 100
    threshold_type      = "PERCENTAGE"
    notification_type   = "ACTUAL"
    subscriber_sns_topic_arns = [
      "arn:aws:sns:ap-south-1:056816919054:hrms-staging-alerts"
    ]
  }
}
