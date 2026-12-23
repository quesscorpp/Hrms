module "ecs_base" {
  source = "../../../modules/ecs-base"
  env    = "staging"
  tags   = { Project = "hrms", Env = "staging", Owner = "rahul" }

  s3_bucket_arns = [
    "arn:aws:s3:::quesscorp-hrms-docs-staging-056816919054",
    "arn:aws:s3:::quesscorp-hrms-payslips-staging-056816919054"
  ]
  kms_key_arns      = ["arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"]
  ses_identity_arns = ["arn:aws:ses:ap-south-1:056816919054:identity/kovuru.hemanth.product@qmail.quesscorp.com", "arn:aws:ses:ap-south-1:056816919054:identity/rahul.dev@qmail.quesscorp.com"]
}

output "cluster_name" { value = module.ecs_base.cluster_name }
output "execution_role_name" { value = module.ecs_base.execution_role_name }
output "execution_role_arn" { value = module.ecs_base.execution_role_arn }
output "task_role_name" { value = module.ecs_base.task_role_name }
output "task_role_arn" { value = module.ecs_base.task_role_arn }

# One-time import of the log group AWS already created. Safe to leave in place after the first apply.
import {
  to = module.ecs_base.aws_cloudwatch_log_group.container_insights
  id = "/aws/ecs/containerinsights/hrms-staging/performance"
}
