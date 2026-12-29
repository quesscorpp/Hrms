
resource "aws_cloudfront_distribution" "this" {
  enabled         = true
  comment         = "HRMS ${var.environment} CloudFront distribution"
  is_ipv6_enabled = true
  price_class     = "PriceClass_100"
  web_acl_id      = var.waf_web_acl_arn

  # ALB Origin
  origin {
    domain_name = var.alb_domain_name
    origin_id   = var.alb_origin_id

    # Optional custom header - used only when configured
    dynamic "custom_header" {
      for_each = (
        var.alb_custom_header_name != null &&
        var.alb_custom_header_value != null
      ) ? [1] : []

      content {
        name  = var.alb_custom_header_name
        value = var.alb_custom_header_value
      }
    }

    custom_origin_config {
      http_port              = 80
      https_port             = 443
      origin_protocol_policy = "http-only"
      origin_ssl_protocols   = ["TLSv1.2"]
    }
  }

  # S3 Static Origin with OAC
  origin {
    domain_name              = "${var.s3_bucket_name}.s3.ap-south-1.amazonaws.com"
    origin_id                = "hrms-s3-static-origin"
    origin_access_control_id = var.s3_origin_access_control_id
  }

  # Default: Application requests to ALB - NO CACHING
  default_cache_behavior {
    target_origin_id       = var.alb_origin_id
    viewer_protocol_policy = "redirect-to-https"

    allowed_methods = [
      "DELETE",
      "GET",
      "HEAD",
      "OPTIONS",
      "PATCH",
      "POST",
      "PUT"
    ]

    cached_methods = ["GET", "HEAD"]

    # Managed-CachingDisabled
    cache_policy_id = "4135ea2d-6df8-4a44-8bf3-1d21e3a9fd26"

    # Forward required headers, cookies and query strings to ALB
    origin_request_policy_id = "33f36d7e-f396-46d9-90e0-52428a34d9dc"
  }

  # Static company logos - CACHING ENABLED
  ordered_cache_behavior {
    path_pattern           = "/logos/*"
    target_origin_id       = "hrms-s3-static-origin"
    viewer_protocol_policy = "redirect-to-https"

    allowed_methods = ["GET", "HEAD", "OPTIONS"]
    cached_methods  = ["GET", "HEAD"]

    # Managed-CachingOptimized
    cache_policy_id = "658327ea-f89d-4fab-a63d-7e88639e58f6"
  }

  # Company logo presigned URL prefix - CACHING DISABLED
  ordered_cache_behavior {
    path_pattern           = "/company-logos/*"
    target_origin_id       = "hrms-s3-static-origin"
    viewer_protocol_policy = "redirect-to-https"

    allowed_methods = ["GET", "HEAD", "OPTIONS"]
    cached_methods  = ["GET", "HEAD"]

    # Managed-CachingDisabled
    cache_policy_id = "4135ea2d-6df8-44a3-9df3-4b5a84be39ad"
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  viewer_certificate {
    cloudfront_default_certificate = true
    minimum_protocol_version       = "TLSv1.2_2021"
  }

  tags = {
    project = "hrms"
    env     = var.environment
    owner   = "infrastructure"
  }
}

# S3 Bucket Policy
data "aws_iam_policy_document" "s3_cloudfront" {
  # Preserve HTTPS-only access
  statement {
    sid    = "DenyInsecureTransport"
    effect = "Deny"

    principals {
      type        = "*"
      identifiers = ["*"]
    }

    actions = ["s3:*"]

    resources = [
      "arn:aws:s3:::${var.s3_bucket_name}",
      "arn:aws:s3:::${var.s3_bucket_name}/*"
    ]

    condition {
      test     = "Bool"
      variable = "aws:SecureTransport"
      values   = ["false"]
    }
  }

  # Allow CloudFront to read S3 objects
  statement {
    sid    = "AllowCloudFrontServicePrincipalReadOnly"
    effect = "Allow"

    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }

    actions = ["s3:GetObject"]

    resources = [
      "arn:aws:s3:::${var.s3_bucket_name}/*"
    ]

    condition {
      test     = "StringEquals"
      variable = "AWS:SourceArn"
      values   = [aws_cloudfront_distribution.this.arn]
    }
  }
}

resource "aws_s3_bucket_policy" "cloudfront" {
  bucket = var.s3_bucket_name
  policy = data.aws_iam_policy_document.s3_cloudfront.json
}
