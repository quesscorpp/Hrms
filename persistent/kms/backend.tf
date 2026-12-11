terraform {
  backend "s3" {
    bucket         = "quesscorp-hrms-terraform-state-056816919054"
    key            = "persistent/kms/terraform.tfstate"
    region         = "ap-south-1"
    dynamodb_table = "hrms-terraform-state-locks"
    encrypt        = true
  }
}
