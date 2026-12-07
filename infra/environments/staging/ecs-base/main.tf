module "ecs_base" {
  source = "../../../modules/ecs-base"
  env    = "staging"
  tags   = { Project = "hrms", Env = "staging", Owner = "rahul" }

  # Fill these in later, when Hemant has created the buckets and the SES sender:
  s3_bucket_arns = ["arn:aws:s3:::hrms-docs-staging", "arn:aws:s3:::hrms-payslips-staging"]
  # ses_identity_arns = ["arn:aws:ses:ap-south-1:056816919054:identity/<sender-email-or-domain>"]
}

output "cluster_name" { value = module.ecs_base.cluster_name }
output "execution_role_name" { value = module.ecs_base.execution_role_name }
output "execution_role_arn" { value = module.ecs_base.execution_role_arn }
output "task_role_name" { value = module.ecs_base.task_role_name }
output "task_role_arn" { value = module.ecs_base.task_role_arn }
