output "configuration_recorder_name" {
  value = aws_config_configuration_recorder.hrms.name
}

output "delivery_channel_name" {
  value = aws_config_delivery_channel.hrms.name
}

output "managed_rule_names" {
  value = [for rule in aws_config_config_rule.managed : rule.name]
}
