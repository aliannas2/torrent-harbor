output "site_url" {
  value = "https://${local.fqdn}"
}

output "site_bucket" {
  value = aws_s3_bucket.site.id
}

output "redirect_hosts" {
  value = [local.www_fqdn, local.legacy_fqdn]
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.site.id
}

output "cloudfront_domain_name" {
  value = aws_cloudfront_distribution.site.domain_name
}

output "certificate_arn" {
  value = aws_acm_certificate.site.arn
}

# Set these as GitHub repository variables (not secrets) for .github/workflows/site.yml.
output "github_actions_variables" {
  value = {
    AWS_ROLE_ARN       = aws_iam_role.github_deploy.arn
    SITE_BUCKET        = aws_s3_bucket.site.id
    CF_DISTRIBUTION_ID = aws_cloudfront_distribution.site.id
  }
}

# Private CloudFront access logs (no client IPs), read by scripts/apk_downloads.sh.
output "logs_bucket" {
  value = aws_s3_bucket.logs.id
}
