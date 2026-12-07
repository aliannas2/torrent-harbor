# One certificate for the canonical domain, www and the legacy host, so the distribution
# can serve all three and redirect the other two.
resource "aws_acm_certificate" "site" {
  domain_name               = local.fqdn
  subject_alternative_names = [local.www_fqdn, local.legacy_fqdn]
  validation_method         = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_route53_record" "cert_validation" {
  for_each = {
    for o in aws_acm_certificate.site.domain_validation_options : o.domain_name => o
  }

  zone_id         = endswith(each.key, ".${var.legacy_zone_name}") ? data.aws_route53_zone.legacy.zone_id : data.aws_route53_zone.site.zone_id
  name            = each.value.resource_record_name
  type            = each.value.resource_record_type
  records         = [each.value.resource_record_value]
  ttl             = 300
  allow_overwrite = true
}

resource "aws_acm_certificate_validation" "site" {
  certificate_arn         = aws_acm_certificate.site.arn
  validation_record_fqdns = [for r in aws_route53_record.cert_validation : r.fqdn]
}
