terraform {
  backend "s3" {
    bucket         = "quesscorp-hrms-terraform-state-056816919054"
    key            = "production/terraform.tfstate"
    region         = "ap-south-1"
    encrypt        = true
    dynamodb_table = "hrms-terraform-state-locks"
  }
}