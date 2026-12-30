# State bucket created by Julius (J-31).
terraform {
  backend "s3" {
    bucket       = "quesscorp-hrms-terraform-state-056816919054"
    key          = "staging/ecs-base/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    use_lockfile = true
  }
}
