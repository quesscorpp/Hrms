module "secrets" {
  source = "../../../modules/secrets"
  env    = "staging"
  tags   = { Project = "hrms", Env = "staging", Owner = "rahul" }

  # Fill these in later, after R-4 creates the execution role:
   execution_role_name = "hrms-staging-ecs-execution"
}

output "secret_arns" { value = module.secrets.secret_arns }
