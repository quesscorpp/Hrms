terraform {
  backend "s3" {
    bucket         = "quesscorp-hrms-terraform-state-056816919054"
    key            = "persistent/terraform.tfstate"
    region         = "ap-south-1"
    encrypt        = true
    dynamodb_table = "hrms-terraform-state-locks"
    kms_key_id     = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"
  }
}