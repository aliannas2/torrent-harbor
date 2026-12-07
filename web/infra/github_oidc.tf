# Keyless CI: .github/workflows/site.yml assumes this role through the account's existing
# GitHub OIDC provider. It can only sync site/ and invalidate this distribution; it cannot
# touch download/ (APKs) or any other bucket.
resource "aws_iam_role" "github_deploy" {
  name                 = "${var.project_name}-github-deploy"
  max_session_duration = 3600

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect    = "Allow"
        Principal = { Federated = data.aws_iam_openid_connect_provider.github.arn }
        Action    = "sts:AssumeRoleWithWebIdentity"
        Condition = {
          StringEquals = {
            "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
            # The repository uses GitHub's immutable subject claim (owner@id/repo@id); keep the
            # name form too so the role still works if that setting is turned off.
            "token.actions.githubusercontent.com:sub" = [
              "repo:${var.github_repository}:ref:refs/heads/${var.github_branch}",
              "repo:${var.github_repository_immutable}:ref:refs/heads/${var.github_branch}",
            ]
          }
        }
      },
    ]
  })
}

resource "aws_iam_role_policy" "github_deploy" {
  name = "deploy-site-prefix"
  role = aws_iam_role.github_deploy.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid      = "ListSitePrefix"
        Effect   = "Allow"
        Action   = "s3:ListBucket"
        Resource = aws_s3_bucket.site.arn
        Condition = {
          StringLike = { "s3:prefix" = ["${local.site_prefix}/", "${local.site_prefix}/*"] }
        }
      },
      {
        Sid      = "SyncSitePrefix"
        Effect   = "Allow"
        Action   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"]
        Resource = "${aws_s3_bucket.site.arn}/${local.site_prefix}/*"
      },
      {
        Sid      = "Invalidate"
        Effect   = "Allow"
        Action   = "cloudfront:CreateInvalidation"
        Resource = aws_cloudfront_distribution.site.arn
      },
    ]
  })
}
