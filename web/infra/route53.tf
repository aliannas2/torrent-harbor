locals {
  alias_records = merge([
    for key, host in local.site_hosts : {
      for type in ["A", "AAAA"] : "${key}-${type}" => merge(host, { type = type })
    }
  ]...)
}

resource "aws_route53_record" "site" {
  for_each = local.alias_records

  zone_id = each.value.zone_id
  name    = each.value.name
  type    = each.value.type

  alias {
    name                   = aws_cloudfront_distribution.site.domain_name
    zone_id                = aws_cloudfront_distribution.site.hosted_zone_id
    evaluate_target_health = false
  }
}

resource "aws_route53_record" "site_txt" {
  count = length(var.apex_txt_records) > 0 ? 1 : 0

  zone_id = data.aws_route53_zone.site.zone_id
  name    = local.fqdn
  type    = "TXT"
  ttl     = 300
  records = var.apex_txt_records
}

# The first records, for torrentharbor.annasali.cloud, are kept as the legacy redirect host.
moved {
  from = aws_route53_record.site_a
  to   = aws_route53_record.site["legacy-A"]
}

moved {
  from = aws_route53_record.site_aaaa
  to   = aws_route53_record.site["legacy-AAAA"]
}
