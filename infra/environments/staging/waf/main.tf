provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project = "hrms"
      Env     = var.env
      Owner   = "rahul"
    }
  }
}

data "aws_caller_identity" "current" {}

locals {
  name       = "hrms-${var.env}-waf"
  account_id = data.aws_caller_identity.current.account_id

  # The three AWS managed rule sets and their order (lower number runs first).
  managed_rules = {
    common     = { name = "AWSManagedRulesCommonRuleSet", priority = 10 }
    bad_inputs = { name = "AWSManagedRulesKnownBadInputsRuleSet", priority = 20 }
    sqli       = { name = "AWSManagedRulesSQLiRuleSet", priority = 30 }
  }
}

resource "aws_wafv2_web_acl" "this" {
  name        = local.name
  description = "HRMS ${var.env} web firewall ${var.waf_scope}"
  scope       = var.waf_scope

  default_action {
    allow {}
  }

  # Rules 10, 20 and 30: the three AWS managed rule sets.
  dynamic "rule" {
    for_each = local.managed_rules

    content {
      name     = rule.key
      priority = rule.value.priority

      override_action {
        dynamic "none" {
          for_each = var.waf_mode == "block" ? [1] : []
          content {}
        }
        dynamic "count" {
          for_each = var.waf_mode == "count" ? [1] : []
          content {}
        }
      }

      statement {
        managed_rule_group_statement {
          name        = rule.value.name
          vendor_name = "AWS"
        }
      }

      visibility_config {
        cloudwatch_metrics_enabled = true
        metric_name                = rule.key
        sampled_requests_enabled   = true
      }
    }
  }

  # Rule 40: too many requests to /login from one visitor.
  rule {
    name     = "rate-login"
    priority = 40

    action {
      dynamic "block" {
        for_each = var.waf_mode == "block" ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_mode == "count" ? [1] : []
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit              = var.login_rate_limit
        aggregate_key_type = "IP"

        scope_down_statement {
          byte_match_statement {
            search_string         = var.login_path
            positional_constraint = "STARTS_WITH"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "rate-login"
      sampled_requests_enabled   = true
    }
  }

  # Rule 50: too many requests to /api/payroll from one visitor.
  rule {
    name     = "rate-payroll"
    priority = 50

    action {
      dynamic "block" {
        for_each = var.waf_mode == "block" ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_mode == "count" ? [1] : []
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit              = var.payroll_rate_limit
        aggregate_key_type = "IP"

        scope_down_statement {
          byte_match_statement {
            search_string         = var.payroll_path
            positional_constraint = "STARTS_WITH"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "rate-payroll"
      sampled_requests_enabled   = true
    }
  }

  # Rule 60: too many forgot-password requests from one visitor (Count mode first).
  rule {
    name     = "rate-forgot-password"
    priority = 60

    action {
      dynamic "block" {
        for_each = var.waf_mode == "block" ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_mode == "count" ? [1] : []
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit              = var.forgot_password_rate_limit
        aggregate_key_type = "IP"

        scope_down_statement {
          byte_match_statement {
            search_string         = var.forgot_password_path
            positional_constraint = "STARTS_WITH"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "rate-forgot-password"
      sampled_requests_enabled   = true
    }
  }

  # Rule 70: too many reset-password requests from one visitor (Count mode first).
  rule {
    name     = "rate-reset-password"
    priority = 70

    action {
      dynamic "block" {
        for_each = var.waf_mode == "block" ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_mode == "count" ? [1] : []
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit              = var.reset_password_rate_limit
        aggregate_key_type = "IP"

        scope_down_statement {
          byte_match_statement {
            search_string         = var.reset_password_path
            positional_constraint = "STARTS_WITH"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "rate-reset-password"
      sampled_requests_enabled   = true
    }
  }

  # Rule 80: too many payslip requests from one visitor (Count mode first).
  rule {
    name     = "rate-payslips"
    priority = 80

    action {
      dynamic "block" {
        for_each = var.waf_mode == "block" ? [1] : []
        content {}
      }
      dynamic "count" {
        for_each = var.waf_mode == "count" ? [1] : []
        content {}
      }
    }

    statement {
      rate_based_statement {
        limit              = var.payslips_rate_limit
        aggregate_key_type = "IP"

        scope_down_statement {
          byte_match_statement {
            search_string         = var.payslips_path
            positional_constraint = "STARTS_WITH"

            field_to_match {
              uri_path {}
            }

            text_transformation {
              priority = 0
              type     = "NONE"
            }
          }
        }
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "rate-payslips"
      sampled_requests_enabled   = true
    }
  }

  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = local.name
    sampled_requests_enabled   = true
  }
}

# The WAF log. The name must start with aws-waf-logs- and the group must be in the same region as the web ACL.
# It is not encrypted with KMS for staging (PM allowed it). Hemant (H-4) checks if the Mumbai logs key can be used.
# Changing scope or region needs a destroy first (see the runbook).
resource "aws_cloudwatch_log_group" "waf" {
  name              = "aws-waf-logs-hrms-${var.env}"
  retention_in_days = var.log_retention_days
}

# Lets the WAF log delivery service write into the log group.
data "aws_iam_policy_document" "waf_logs" {
  statement {
    effect = "Allow"

    principals {
      type        = "Service"
      identifiers = ["delivery.logs.amazonaws.com"]
    }

    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.waf.arn}:*"]

    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:aws:logs:${var.aws_region}:${local.account_id}:*"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [local.account_id]
    }
  }
}

resource "aws_cloudwatch_log_resource_policy" "waf" {
  policy_name     = "hrms-${var.env}-waf-logs"
  policy_document = data.aws_iam_policy_document.waf_logs.json
}

resource "aws_wafv2_web_acl_logging_configuration" "this" {
  resource_arn            = aws_wafv2_web_acl.this.arn
  log_destination_configs = [aws_cloudwatch_log_group.waf.arn]

  redacted_fields {
    single_header {
      name = "authorization"
    }
  }

  redacted_fields {
    single_header {
      name = "cookie"
    }
  }
  depends_on = [aws_cloudwatch_log_resource_policy.waf]
}

# Attach the REGIONAL web ACL to the ALB. Off by default; switch on after the deploy.
data "aws_lb" "alb" {
  count = var.attach_to_alb ? 1 : 0
  name  = var.alb_name
}

resource "aws_wafv2_web_acl_association" "alb" {
  count        = var.attach_to_alb ? 1 : 0
  resource_arn = data.aws_lb.alb[0].arn
  web_acl_arn  = aws_wafv2_web_acl.this.arn

  lifecycle {
    precondition {
      condition     = var.waf_scope == "REGIONAL"
      error_message = "Only a REGIONAL web ACL can be attached to an ALB."
    }
  }
}
