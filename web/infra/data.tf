# Existing, shared resources: looked up only, never managed by this root.
data "aws_caller_identity" "current" {}

# Created by the Route 53 domain registration of torrentharbor.org.
data "aws_route53_zone" "site" {
  name         = var.domain_name
  private_zone = false
}

# The portfolio's zone; this root only adds records for the legacy redirect host.
data "aws_route53_zone" "legacy" {
  name         = var.legacy_zone_name
  private_zone = false
}

data "aws_iam_openid_connect_provider" "github" {
  url = "https://token.actions.githubusercontent.com"
}

data "aws_cloudfront_cache_policy" "caching_optimized" {
  name = "Managed-CachingOptimized"
}

locals {
  fqdn        = var.domain_name
  www_fqdn    = "www.${var.domain_name}"
  legacy_fqdn = "${var.legacy_subdomain}.${var.legacy_zone_name}"

  # Every host the distribution answers; all but fqdn redirect to it.
  site_hosts = {
    apex   = { name = local.fqdn, zone_id = data.aws_route53_zone.site.zone_id }
    www    = { name = local.www_fqdn, zone_id = data.aws_route53_zone.site.zone_id }
    legacy = { name = local.legacy_fqdn, zone_id = data.aws_route53_zone.legacy.zone_id }
  }

  bucket_name     = "${var.project_name}-${data.aws_caller_identity.current.account_id}"
  site_prefix     = "site"
  download_prefix = "download"
}
