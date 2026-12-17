# autoscaling.tf  -  goes in infra/environments/staging/ecs-services/
# Auto scaling for api and web only. The worker is NOT scaled (it must stay at 1 so payroll jobs are not run twice).
# DRAFT written without running Terraform. Run terraform validate, then plan only, before anything else.

variable "autoscaling_min_capacity" {
  type    = number
  default = 1
}

variable "autoscaling_max_capacity" {
  type    = number
  default = 2
}

variable "autoscaling_cpu_target" {
  type    = number
  default = 60
}

variable "autoscaling_requests_per_target" {
  type    = number
  default = 500
}

locals {
  autoscaled_services = {
    api = module.api.service_name
    web = module.web.service_name
  }
  target_group_suffix = {
    api = data.terraform_remote_state.alb.outputs.api_target_group_arn_suffix
    web = data.terraform_remote_state.alb.outputs.web_target_group_arn_suffix
  }
}

resource "aws_appautoscaling_target" "this" {
  for_each           = local.autoscaled_services
  service_namespace  = "ecs"
  scalable_dimension = "ecs:service:DesiredCount"
  resource_id        = "service/${data.terraform_remote_state.ecs_base.outputs.cluster_name}/${each.value}"
  min_capacity       = var.autoscaling_min_capacity
  max_capacity       = var.autoscaling_max_capacity
}

resource "aws_appautoscaling_policy" "cpu" {
  for_each           = local.autoscaled_services
  name               = "hrms-staging-${each.key}-cpu-target"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = aws_appautoscaling_target.this[each.key].service_namespace
  scalable_dimension = aws_appautoscaling_target.this[each.key].scalable_dimension
  resource_id        = aws_appautoscaling_target.this[each.key].resource_id

  target_tracking_scaling_policy_configuration {
    target_value       = var.autoscaling_cpu_target
    scale_out_cooldown = 60
    scale_in_cooldown  = 300
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
  }
}

resource "aws_appautoscaling_policy" "requests" {
  for_each           = local.autoscaled_services
  name               = "hrms-staging-${each.key}-requests-per-target"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = aws_appautoscaling_target.this[each.key].service_namespace
  scalable_dimension = aws_appautoscaling_target.this[each.key].scalable_dimension
  resource_id        = aws_appautoscaling_target.this[each.key].resource_id

  target_tracking_scaling_policy_configuration {
    target_value       = var.autoscaling_requests_per_target
    scale_out_cooldown = 60
    scale_in_cooldown  = 300
    predefined_metric_specification {
      predefined_metric_type = "ALBRequestCountPerTarget"
      resource_label         = "${data.terraform_remote_state.alb.outputs.alb_arn_suffix}/${local.target_group_suffix[each.key]}"
    }
  }
}
