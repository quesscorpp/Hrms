# Application Load Balancer. HTTP on port 80 today (team lead, 4 Dec). Everything marked "OFF by default" below
# changes nothing until its variable is switched on, so a plan with the defaults shows no change.
resource "aws_lb" "this" {
  name                       = "hrms-staging-alb"
  load_balancer_type         = "application"
  internal                   = false
  security_groups            = [var.alb_security_group_id]
  subnets                    = var.public_subnet_ids
  drop_invalid_header_fields = true
  enable_deletion_protection = false # staging

  # Access logs: OFF by default. Switched on only when a bucket name is given (Hemant creates the bucket).
  dynamic "access_logs" {
    for_each = var.alb_log_bucket != "" ? [1] : []
    content {
      bucket  = var.alb_log_bucket
      prefix  = "alb"
      enabled = true
    }
  }
}

resource "aws_lb_target_group" "api" {
  name                 = "hrms-staging-api-tg"
  port                 = var.api_port
  protocol             = "HTTP"
  vpc_id               = var.vpc_id
  target_type          = "ip" # Fargate tasks register by IP
  deregistration_delay = 30

  health_check {
    path                = var.health_check_path
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_lb_target_group" "web" {
  name                 = "hrms-staging-web-tg"
  port                 = var.web_port
  protocol             = "HTTP"
  vpc_id               = var.vpc_id
  target_type          = "ip"
  deregistration_delay = 30

  health_check {
    path                = var.health_check_path
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

# The origin header value is read from Secrets Manager by Terraform, only when the header rules are switched on.
# Nobody reads the value by hand. It ends up in this state file (accepted for the test gate).
data "aws_secretsmanager_secret_version" "origin_header" {
  count     = var.enable_origin_header_rules ? 1 : 0
  secret_id = var.origin_header_secret_name
}

locals {
  origin_header_value = var.enable_origin_header_rules ? sensitive(jsondecode(data.aws_secretsmanager_secret_version.origin_header[0].secret_string)["header_value"]) : ""
}

# Port 80 listener. Default: everything goes to the web app.
# lock_down_alb (OFF by default) turns the default into a fixed 403. redirect_http_to_https (OFF) turns it into a redirect.
resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.this.arn
  port              = 80
  protocol          = "HTTP"

  dynamic "default_action" {
    for_each = (!var.lock_down_alb && !var.redirect_http_to_https) ? [1] : []
    content {
      type             = "forward"
      target_group_arn = aws_lb_target_group.web.arn
    }
  }

  dynamic "default_action" {
    for_each = var.lock_down_alb ? [1] : []
    content {
      type = "fixed-response"
      fixed_response {
        content_type = "text/plain"
        message_body = "Forbidden"
        status_code  = "403"
      }
    }
  }

  dynamic "default_action" {
    for_each = var.redirect_http_to_https ? [1] : []
    content {
      type = "redirect"
      redirect {
        port        = "443"
        protocol    = "HTTPS"
        status_code = "HTTP_301"
      }
    }
  }

  lifecycle {
    precondition {
      condition     = !var.lock_down_alb || var.enable_origin_header_rules
      error_message = "lock_down_alb needs enable_origin_header_rules = true."
    }
    precondition {
      condition     = !(var.lock_down_alb && var.redirect_http_to_https)
      error_message = "lock_down_alb and redirect_http_to_https cannot both be true."
    }
    precondition {
      condition     = !var.redirect_http_to_https || var.enable_https
      error_message = "redirect_http_to_https needs enable_https = true."
    }
  }
}

# /api/* goes to the API (API routes are under /api/v1/). This is the open rule used today.
# It is removed only when lock_down_alb is switched on (after CloudFront works).
resource "aws_lb_listener_rule" "api" {
  count        = var.lock_down_alb ? 0 : 1
  listener_arn = aws_lb_listener.http.arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.api.arn
  }

  condition {
    path_pattern {
      values = ["/api/*"]
    }
  }
}

moved {
  from = aws_lb_listener_rule.api
  to   = aws_lb_listener_rule.api[0]
}

# Header rules (OFF by default): only requests that carry the CloudFront header are accepted.
resource "aws_lb_listener_rule" "api_header" {
  count        = var.enable_origin_header_rules ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 5

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.api.arn
  }

  condition {
    path_pattern {
      values = ["/api/*"]
    }
  }

  condition {
    http_header {
      http_header_name = var.origin_header_name
      values           = [local.origin_header_value]
    }
  }
}

resource "aws_lb_listener_rule" "web_header" {
  count        = var.enable_origin_header_rules ? 1 : 0
  listener_arn = aws_lb_listener.http.arn
  priority     = 20

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.web.arn
  }

  condition {
    path_pattern {
      values = ["/*"]
    }
  }

  condition {
    http_header {
      http_header_name = var.origin_header_name
      values           = [local.origin_header_value]
    }
  }
}

# Fallback if CloudFront stays blocked: HTTPS listener with an ACM certificate (OFF by default).
resource "aws_lb_listener" "https" {
  count             = var.enable_https ? 1 : 0
  load_balancer_arn = aws_lb.this.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.certificate_arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.web.arn
  }

  lifecycle {
    precondition {
      condition     = var.certificate_arn != ""
      error_message = "enable_https needs certificate_arn (the ACM certificate in ap-south-1)."
    }
  }
}

resource "aws_lb_listener_rule" "api_https" {
  count        = var.enable_https ? 1 : 0
  listener_arn = aws_lb_listener.https[0].arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.api.arn
  }

  condition {
    path_pattern {
      values = ["/api/*"]
    }
  }
}