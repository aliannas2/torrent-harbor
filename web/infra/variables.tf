variable "aws_region" {
  description = "Region for the bucket. CloudFront certificates must be in us-east-1."
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Prefix for resource names"
  type        = string
  default     = "torrent-harbor-web"
}

variable "domain_name" {
  description = "Canonical site domain. Registered in Route 53, which created its public hosted zone."
  type        = string
  default     = "torrentharbor.org"
}

variable "legacy_zone_name" {
  description = "Zone of the first site address, kept only to redirect to domain_name"
  type        = string
  default     = "annasali.cloud"
}

variable "legacy_subdomain" {
  description = "Host label of the first site address in legacy_zone_name"
  type        = string
  default     = "torrentharbor"
}

variable "github_repository" {
  description = "GitHub repo (owner/name) allowed to deploy the site via OIDC"
  type        = string
  default     = "aliannas2/torrent-harbor"
}

variable "github_branch" {
  description = "Only workflows on this branch can assume the deploy role"
  type        = string
  default     = "main"
}

variable "github_repository_immutable" {
  description = "Immutable OIDC subject form of the repository (owner@owner_id/repo@repo_id), from GET /repos/{repo}/actions/oidc/customization/sub"
  type        = string
  default     = "aliannas2@58392315/torrent-harbor@1458764691"
}

variable "access_log_retention_days" {
  description = "Days CloudFront access logs are kept before S3 deletes them."
  type        = number
  default     = 90
}

variable "apex_txt_records" {
  description = "Apex TXT records for domain_name (e.g. search-engine site verification)."
  type        = list(string)
  default = [
    "google-site-verification=rNmHZDIRoxOIJoiOleCP9LagSM3DCHfZwaGxwKRXXIk",
  ]
}
