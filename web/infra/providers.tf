terraform {
  required_version = ">= 1.5"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }

  # Own workspace; never shares state with the portfolio's "portfolio-prod".
  cloud {
    organization = "Boogey"
    workspaces {
      name = "torrent-harbor-web-prod"
    }
  }
}

# Credentials come from the environment (local AWS_PROFILE with the workspace in Local
# execution mode, or sensitive env vars in the workspace). None are declared here.
provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project   = "torrent-harbor-web"
      ManagedBy = "terraform"
    }
  }
}
