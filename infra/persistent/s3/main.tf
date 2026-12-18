terraform {
  required_version = ">= 1.10.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }

  backend "s3" {
    bucket       = "quesscorp-hrms-terraform-state-056816919054"
    key          = "hrms/persistent/s3/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    kms_key_id   = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"
    use_lockfile = true
  }
}

provider "aws" {
  region = "ap-south-1"
}

module "s3" {
  source = "../../modules/s3"


  static_bucket_name    = "quesscorp-hrms-static-staging-056816919054"
  documents_bucket_name = "quesscorp-hrms-docs-staging-056816919054"
  payslips_bucket_name  = "quesscorp-hrms-payslips-staging-056816919054"
  logs_bucket_name      = "quesscorp-hrms-logs-staging-056816919054"

  kms_key_arn = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"

  environment = "staging"

  tags = {
    Project     = "HRMS"
    Environment = "staging"
    ManagedBy   = "Terraform"
    Owner       = "QuessCorp"
  }
}