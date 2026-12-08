output "alb_dns_name" {
  description = "Julius needs this for the Route 53 record"
  value       = aws_lb.this.dns_name
}

output "alb_zone_id" {
  description = "Julius needs this for the Route 53 record"
  value       = aws_lb.this.zone_id
}

output "alb_arn" {
  value = aws_lb.this.arn
}

# Hemant's 5xx alarm uses these
output "alb_arn_suffix" {
  value = aws_lb.this.arn_suffix
}

output "api_target_group_arn" {
  value = aws_lb_target_group.api.arn
}

output "web_target_group_arn" {
  value = aws_lb_target_group.web.arn
}

output "api_target_group_arn_suffix" {
  value = aws_lb_target_group.api.arn_suffix
}

output "web_target_group_arn_suffix" {
  value = aws_lb_target_group.web.arn_suffix
}

output "listener_arn" {
  value = aws_lb_listener.http.arn
}
