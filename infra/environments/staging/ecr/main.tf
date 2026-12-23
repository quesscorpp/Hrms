module "ecr" {
  source = "../../../modules/ecr"
  tags   = { Project = "hrms", Env = "staging", Owner = "rahul" }
}

output "repository_urls" { value = module.ecr.repository_urls }
output "repository_arns" { value = module.ecr.repository_arns }
