
# ============================================================
# 1. Terraform State S3 Bucket
# ============================================================

resource "aws_s3_bucket" "terraform_state" {
  bucket = "quesscorp-hrms-terraform-state-056816919054"

  tags = {
    Name        = "HRMS Terraform State"
    Project     = "HRMS"
    Environment = "Shared"
    ManagedBy   = "Terraform"
  }

  lifecycle {
    prevent_destroy = true
  }
}

# ============================================================
# 2. Enable Bucket Versioning
# ============================================================

resource "aws_s3_bucket_versioning" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  versioning_configuration {
    status = "Enabled"
  }
}

# ============================================================
# 3. Enable AWS KMS Encryption
# ============================================================

resource "aws_s3_bucket_server_side_encryption_configuration" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm     = "aws:kms"
      kms_master_key_id = "arn:aws:kms:ap-south-1:056816919054:key/c820af60-929e-436b-a38e-dcd169a2ba39"
    }

    bucket_key_enabled = true
  }
}

# ============================================================
# 4. Block Public Access
# ============================================================

resource "aws_s3_bucket_public_access_block" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# ============================================================
# 5. DynamoDB State Lock Table
# ============================================================

resource "aws_dynamodb_table" "terraform_locks" {
  name         = "hrms-terraform-state-locks"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "LockID"

  attribute {
    name = "LockID"
    type = "S"
  }

  tags = {
    Name      = "HRMS Terraform State Locks"
    Project   = "HRMS"
    ManagedBy = "Terraform"
  }

  lifecycle {
    prevent_destroy = true
  }
}
