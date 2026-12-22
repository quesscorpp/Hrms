# H-5: HRMS CLOUDWATCH MONITORING ALARMS

# 1. RDS CPU UTILIZATION ALARM

resource "aws_cloudwatch_metric_alarm" "rds_cpu" {
  alarm_name          = "hrms-${var.environment}-rds-cpu-high"
  alarm_description   = "Triggers when HRMS RDS CPU utilization exceeds the configured threshold"
  comparison_operator = "GreaterThanThreshold"

  evaluation_periods = var.alarm_evaluation_periods
  period             = 300
  metric_name        = "CPUUtilization"
  namespace          = "AWS/RDS"
  statistic          = "Average"
  threshold          = var.rds_cpu_threshold

  dimensions = {
    DBInstanceIdentifier = var.db_instance_identifier
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-rds-cpu-high"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# 2. ALB 5XX ERROR RATE ALARM

resource "aws_cloudwatch_metric_alarm" "alb_5xx_error_rate" {
  alarm_name          = "hrms-${var.environment}-alb-5xx-error-rate"
  alarm_description   = "Triggers when ALB 5XX error rate exceeds 2 percent"
  comparison_operator = "GreaterThanThreshold"

  evaluation_periods = var.alarm_evaluation_periods
  threshold          = var.alb_5xx_error_rate_threshold
  treat_missing_data = "notBreaching"

  metric_query {
    id          = "error_rate"
    expression  = "IF(requests > 0, 100 * (elb_5xx + target_5xx) / requests, 0)"
    label       = "ALB 5XX Error Rate (%)"
    return_data = true
  }

  metric_query {
    id = "elb_5xx"

    metric {
      metric_name = "HTTPCode_ELB_5XX_Count"
      namespace   = "AWS/ApplicationELB"
      period      = var.alarm_period_seconds
      stat        = "Sum"

      dimensions = {
        LoadBalancer = var.alb_arn_suffix
      }
    }

    return_data = false
  }

  metric_query {
    id = "target_5xx"

    metric {
      metric_name = "HTTPCode_Target_5XX_Count"
      namespace   = "AWS/ApplicationELB"
      period      = var.alarm_period_seconds
      stat        = "Sum"

      dimensions = {
        LoadBalancer = var.alb_arn_suffix
      }
    }

    return_data = false
  }

  metric_query {
    id = "requests"

    metric {
      metric_name = "RequestCount"
      namespace   = "AWS/ApplicationELB"
      period      = var.alarm_period_seconds
      stat        = "Sum"

      dimensions = {
        LoadBalancer = var.alb_arn_suffix
      }
    }

    return_data = false
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-alb-5xx-error-rate"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# 3. ECS CPU UTILIZATION ALARMS

resource "aws_cloudwatch_metric_alarm" "ecs_cpu" {
  for_each = toset(var.ecs_service_names)

  alarm_name = format(
    "hrms-%s-%s-cpu-high",
    var.environment,
    trimprefix(each.key, "hrms-${var.environment}-")
  )

  alarm_description   = "Triggers when ECS service CPU utilization exceeds the configured threshold"
  comparison_operator = "GreaterThanThreshold"

  evaluation_periods = var.alarm_evaluation_periods
  period             = var.alarm_period_seconds
  metric_name        = "CPUUtilization"
  namespace          = "AWS/ECS"
  statistic          = "Average"
  threshold          = var.ecs_cpu_threshold

  dimensions = {
    ClusterName = var.ecs_cluster_name
    ServiceName = each.key
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name = format(
      "hrms-%s-%s-cpu-high",
      var.environment,
      trimprefix(each.key, "hrms-${var.environment}-")
    )
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# 4. ECS MEMORY UTILIZATION ALARMS

resource "aws_cloudwatch_metric_alarm" "ecs_memory" {
  for_each = toset(var.ecs_service_names)

  alarm_name = format(
    "hrms-%s-%s-memory-high",
    var.environment,
    trimprefix(each.key, "hrms-${var.environment}-")
  )

  alarm_description   = "Triggers when ECS service memory utilization exceeds the configured threshold"
  comparison_operator = "GreaterThanThreshold"

  evaluation_periods = var.alarm_evaluation_periods
  period             = var.alarm_period_seconds
  metric_name        = "MemoryUtilization"
  namespace          = "AWS/ECS"
  statistic          = "Average"
  threshold          = var.ecs_memory_threshold

  dimensions = {
    ClusterName = var.ecs_cluster_name
    ServiceName = each.key
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name = format(
      "hrms-%s-%s-memory-high",
      var.environment,
      trimprefix(each.key, "hrms-${var.environment}-")
    )
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# 5. REDIS MEMORY UTILIZATION ALARM

resource "aws_cloudwatch_metric_alarm" "redis_memory" {
  alarm_name          = "hrms-${var.environment}-redis-memory-high"
  alarm_description   = "Triggers when HRMS Redis memory utilization exceeds the configured threshold"
  comparison_operator = "GreaterThanThreshold"

  evaluation_periods = var.alarm_evaluation_periods
  period             = var.alarm_period_seconds
  metric_name        = "DatabaseMemoryUsagePercentage"
  namespace          = "AWS/ElastiCache"
  statistic          = "Average"
  threshold          = var.redis_memory_threshold

  dimensions = {
    CacheClusterId = var.redis_cache_cluster_id
    CacheNodeId    = var.redis_cache_node_id
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-redis-memory-high"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

# 6. FAILED PAYROLL JOBS - DLQ METRIC FILTER

resource "aws_cloudwatch_log_metric_filter" "failed_payroll_jobs" {
  for_each = toset([
    "/ecs/hrms-staging-api",
    "/ecs/hrms-staging-worker"
  ])

  name = "hrms-${var.environment}-failed-payroll-jobs-${each.key == "/ecs/hrms-staging-api" ? "api" : "worker"}"

  log_group_name = each.key

  # Permanent payroll failures moved to Dead Letter Queue
  pattern = "\"Job moved to DLQ after\""

  metric_transformation {
    name      = "FailedPayrollJobs"
    namespace = "HRMS/Payroll"
    value     = "1"
  }
}

# 7. ALB UNHEALTHY HOSTS ALARM

resource "aws_cloudwatch_metric_alarm" "alb_unhealthy_hosts" {
  alarm_name          = "hrms-${var.environment}-alb-unhealthy-hosts"
  alarm_description   = "Triggers when one or more HRMS ALB targets become unhealthy"
  comparison_operator = "GreaterThanOrEqualToThreshold"

  evaluation_periods  = 1
  datapoints_to_alarm = 1
  threshold           = 1
  treat_missing_data  = "notBreaching"

  metric_query {
    id          = "api"
    return_data = false

    metric {
      metric_name = "UnHealthyHostCount"
      namespace   = "AWS/ApplicationELB"
      period      = 300
      stat        = "Maximum"

      dimensions = {
        LoadBalancer = var.alb_arn_suffix
        TargetGroup  = "targetgroup/hrms-staging-api-tg/aabfc2b9141b9a83"
      }
    }
  }

  metric_query {
    id          = "web"
    return_data = false

    metric {
      metric_name = "UnHealthyHostCount"
      namespace   = "AWS/ApplicationELB"
      period      = 300
      stat        = "Maximum"

      dimensions = {
        LoadBalancer = var.alb_arn_suffix
        TargetGroup  = "targetgroup/hrms-staging-web-tg/7492c6ef0ed488a5"
      }
    }
  }

  metric_query {
    id          = "total"
    expression  = "api+web"
    label       = "Total Unhealthy Hosts"
    return_data = true
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]

  tags = merge(var.tags, {
    Name        = "hrms-${var.environment}-alb-unhealthy-hosts"
    Environment = var.environment
    Project     = "HRMS"
    ManagedBy   = "Terraform"
  })
}

