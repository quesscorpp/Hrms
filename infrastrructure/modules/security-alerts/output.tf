output "event_rule_arns" {
  description = "EventBridge security alert rule ARNs"

  value = {
    for key, rule in aws_cloudwatch_event_rule.alerts :
    key => rule.arn
  }
}

output "event_rule_names" {
  description = "EventBridge security alert rule names"

  value = {
    for key, rule in aws_cloudwatch_event_rule.alerts :
    key => rule.name
  }
}