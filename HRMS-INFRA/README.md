# HRMS Infrastructure

## Overview
This directory contains Terraform code for managing the AWS infrastructure of the HRMS application.

## AWS Environment
- **Environment:** Staging
- **AWS Region:** ap-south-1 (Mumbai)
- **Infrastructure as Code:** Terraform

## Directory Structure
- `modules/` – Reusable Terraform modules.
- `environments/` – Environment-specific Terraform configurations.
- `persistent/` – Persistent infrastructure resources.

## Important Notes
- Terraform plans must be reviewed before any infrastructure changes.
- Do not run `terraform apply` or `terraform destroy` without explicit approval.
- Sensitive configuration values must not be committed to Git.
- Environment-specific variables should be maintained in untracked `.tfvars` files where appropriate.

## Ownership
Infrastructure code maintained by the HRMS DevOps team.
