# Existing, shared resources: looked up only, never managed by this root.
data "aws_caller_identity" "current" {}

data "aws_route53_zone" "primary" {
  name         = var.zone_name
  private_zone = false
}

# The portfolio's certificate: annasali.cloud with SAN *.annasali.cloud, in us-east-1.
data "aws_acm_certificate" "wildcard" {
  domain      = var.zone_name
  statuses    = ["ISSUED"]
  most_recent = true
}

data "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"
}

data "aws_cloudfront_cache_policy" "caching_optimized" {
  name = "Managed-CachingOptimized"
}

locals {
  fqdn            = "${var.subdomain}.${var.zone_name}"
  bucket_name     = "${var.project_name}-${data.aws_caller_identity.current.account_id}"
  site_prefix     = "site"
  download_prefix = "download"
}
