# State bucket created by Julius (J-31). Key is unique to this environment.
terraform {
  backend "s3" {
    bucket       = "quesscorp-hrms-terraform-state-056816919054"
    key          = "staging/ecs-services/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    use_lockfile = true
  }
}
