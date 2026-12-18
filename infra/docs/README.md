# Infrastructure docs

How the HRMS infrastructure is built, and why. One file per component. All of it is Terraform under `infra/`.

| Doc | Component | Terraform |
|---|---|---|
| [ecr.md](ecr.md) | Container image storage (ECR) | `infra/modules/ecr`, `infra/environments/staging/ecr` |
| [secrets.md](secrets.md) | Secrets Manager secrets and the app's read permission | `infra/modules/secrets`, `infra/environments/staging/secrets` |
| [ecs.md](ecs.md) | ECS cluster and the two task roles | `infra/modules/ecs-base`, `infra/environments/staging/ecs-base` |

## Conventions used everywhere

- **One Terraform state per folder** under `infra/environments/<env>/`, stored in the shared S3 state bucket with a key like `staging/ecr/terraform.tfstate`. A mistake in one component cannot damage another.
- **Names** follow `hrms-<env>-<thing>` (for secrets, `hrms/<env>/<name>`).
- **Tags** on everything: `Project`, `Env`, `Owner`.
- **Region:** `ap-south-1`.
- **No secret values, keys or passwords** in this repository, ever. Values are set with the AWS CLI. This repository is public.
- **Change process:** branch, `terraform plan`, pull request, review, `terraform apply`. Never push to `main`.

## Network layout (team lead's tasks J-39 to J-46, 4 December 2026)

The VPC is `hrms-staging-vpc` (`10.0.0.0/16`, `ap-south-1`), built across three availability zones.

| Part | Where | Why |
|---|---|---|
| Public subnets | 3 (`10.0.1.0/24`, `10.0.2.0/24`, `10.0.3.0/24`) | The load balancer and the NAT gateway |
| Private app subnets | 3 (`10.0.10.0/24`, `10.0.11.0/24`, `10.0.12.0/24`) | ECS tasks |
| NAT gateway | **1**, in the AZ 1a public subnet, one Elastic IP | One NAT instead of three cuts cost (about $32 a month instead of $96, estimate). If that zone fails, private subnets lose internet access, which is acceptable for staging |
| Private route tables | All point to the single NAT | |
| Load balancer (ALB) | Public subnets, HTTP port 80 only | No HTTPS or certificate (TL decision) |

Subnets and security groups are found with Terraform `data` blocks (by tag), not by hardcoded IDs.

## Safe commands

`terraform init`, `fmt`, `validate` and `plan` never change AWS. Only `terraform apply` does.
