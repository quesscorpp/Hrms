# State bucket created by Julius (J-31). Key is unique to this stack.
terraform {
  backend "s3" {
    bucket       = "quesscorp-hrms-terraform-state-056816919054"
    key          = "staging/cognito/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    use_lockfile = true
  }
}
