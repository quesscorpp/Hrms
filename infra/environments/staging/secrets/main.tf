module "secrets" {
  source = "../../../modules/secrets"
  env    = "staging"
  tags   = { Project = "hrms", Env = "staging", Owner = "rahul" }

  # Fill these in later, after R-4 creates the execution role:
  execution_role_name = "hrms-staging-ecs-execution"
  kms_key_arn         = data.terraform_remote_state.kms.outputs.key_arns["secrets"]
  extra_secret_names  = ["sentry-dsn", "initial-admin-password"]
}

output "secret_arns" { value = module.secrets.secret_arns }

# Key ARNs created by R-2 (persistent/kms)
data "terraform_remote_state" "kms" {
  backend = "s3"
  config = {
    bucket = "quesscorp-hrms-terraform-state-056816919054"
    key    = "persistent/kms/terraform.tfstate"
    region = "ap-south-1"
  }
}
