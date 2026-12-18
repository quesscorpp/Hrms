
resource "aws_cloudwatch_dashboard" "hrms" {
  dashboard_name = "hrms-${var.environment}-overview"

  dashboard_body = jsonencode({
    widgets = [
      # 1. WAF - ALLOWED REQUESTS
      {
        type   = "metric"
        x      = 0
        y      = 0
        width  = 12
        height = 6

        properties = {
          title  = "WAF - Allowed Requests"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Sum"

          metrics = [
            [
              "AWS/WAFV2",
              "AllowedRequests",
              "Resource",
              "arn:aws:elasticloadbalancing:ap-south-1:056816919054:loadbalancer/app/hrms-staging-alb/f11cbde73d164d40",
              "ResourceType",
              "ALB"
            ]
          ]
        }
      },

      # 2. ALB - 5XX ERROR RATE
      {
        type   = "metric"
        x      = 12
        y      = 0
        width  = 12
        height = 6

        properties = {
          title  = "ALB - 5XX Error Rate (%)"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Sum"

          metrics = [
            [
              "AWS/ApplicationELB",
              "HTTPCode_ELB_5XX_Count",
              "LoadBalancer",
              var.alb_arn_suffix,
              { id = "m1", visible = false }
            ],
            [
              "AWS/ApplicationELB",
              "HTTPCode_Target_5XX_Count",
              "LoadBalancer",
              var.alb_arn_suffix,
              { id = "m2", visible = false }
            ],
            [
              "AWS/ApplicationELB",
              "RequestCount",
              "LoadBalancer",
              var.alb_arn_suffix,
              { id = "m3", visible = false }
            ],
            [
              {
                expression = "IF(m3>0,100*(m1+m2)/m3,0)"
                id         = "e1"
                label      = "5XX Error Rate"
              }
            ]
          ]
        }
      },

      # 3. ECS - CPU UTILIZATION
      {
        type   = "metric"
        x      = 0
        y      = 6
        width  = 12
        height = 6

        properties = {
          title  = "ECS - CPU Utilization"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Average"

          metrics = [
            for service in var.ecs_service_names : [
              "AWS/ECS",
              "CPUUtilization",
              "ClusterName",
              var.ecs_cluster_name,
              "ServiceName",
              service
            ]
          ]
        }
      },

      # 4. ECS - MEMORY UTILIZATION
      {
        type   = "metric"
        x      = 12
        y      = 6
        width  = 12
        height = 6

        properties = {
          title  = "ECS - Memory Utilization"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Average"

          metrics = [
            for service in var.ecs_service_names : [
              "AWS/ECS",
              "MemoryUtilization",
              "ClusterName",
              var.ecs_cluster_name,
              "ServiceName",
              service
            ]
          ]
        }
      },

      # 5. RDS - CPU UTILIZATION
      {
        type   = "metric"
        x      = 0
        y      = 12
        width  = 12
        height = 6

        properties = {
          title  = "RDS - CPU Utilization"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Average"

          metrics = [
            [
              "AWS/RDS",
              "CPUUtilization",
              "DBInstanceIdentifier",
              var.db_instance_identifier
            ]
          ]
        }
      },

      # 6. REDIS - MEMORY USAGE
      {
        type   = "metric"
        x      = 12
        y      = 12
        width  = 12
        height = 6

        properties = {
          title  = "Redis - Memory Usage (%)"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Average"

          metrics = [
            [
              "AWS/ElastiCache",
              "DatabaseMemoryUsagePercentage",
              "CacheClusterId",
              var.redis_cache_cluster_id,
              "CacheNodeId",
              var.redis_cache_node_id
            ]
          ]
        }
      },

      # 7. WAF - COUNTED VS BLOCKED REQUESTS
      {
        type   = "metric"
        x      = 0
        y      = 18
        width  = 24
        height = 6

        properties = {
          title  = "WAF - Counted vs Blocked Requests (common rule)"
          region = "ap-south-1"
          view   = "timeSeries"
          period = 300
          stat   = "Sum"

          metrics = [
            [
              "AWS/WAFV2",
              "CountedRequests",
              "WebACL",
              "hrms-staging-waf",
              "Rule",
              "common",
              "Region",
              "ap-south-1"
            ],
            [
              "AWS/WAFV2",
              "BlockedRequests",
              "WebACL",
              "hrms-staging-waf",
              "Rule",
              "common",
              "Region",
              "ap-south-1"
            ]
          ]
        }
      }
    ]
  })
}
