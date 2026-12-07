# ECS: cluster and task roles (R-4 part A)

## What it is

Amazon ECS on Fargate runs the app's containers without managing servers. This component builds the parts that need nothing from other teams:

| Name | What it is |
|---|---|
| `hrms-<env>` | The ECS cluster, the home for the services |
| `hrms-<env>-ecs-execution` | **Execution role.** Used by ECS itself, before the app starts, to pull images from ECR and write logs. The secrets read permission (see `secrets.md`) is attached to it too |
| `hrms-<env>-ecs-task` | **Task role.** Used by the running app. Optional S3 and SES permissions, added when the bucket and sender names are known |

## Why it is set up this way

| Decision | Why |
|---|---|
| **Two roles, not one** | The execution role is for infrastructure tasks (pull image, read secrets, write logs). The task role is for the app's own AWS calls. Splitting them gives the app only what it needs. |
| **No access keys in the app** | The app gets temporary credentials from its task role. There is nothing to leak or rotate. |
| **S3 and SES policies are optional** | They are created only when bucket or SES identity ARNs are passed in (`s3_bucket_arns`, `ses_identity_arns`). Until then the task role can do nothing, which is safe. |
| **Container Insights off** | It adds cost. It can be switched on later. |
| **Role names are fixed** | The GitHub deploy role needs `iam:PassRole` on exactly these two roles to start tasks that use them. |

## Where the code is

- `infra/modules/ecs-base`: the cluster, the roles and the optional policies. Outputs: cluster name and ARN, and both roles' names and ARNs.
- `infra/environments/staging/ecs-base`: the staging use of the module, with its own state.

## How to check it

```
cd infra/environments/staging/ecs-base
terraform init
terraform plan
```
Expected: `No changes`.

```
aws ecs describe-clusters --region ap-south-1 --clusters hrms-staging --query "clusters[0].{Name:clusterName,Status:status}"
aws iam list-attached-role-policies --role-name hrms-staging-ecs-execution
```
Expected: cluster `ACTIVE`, and `AmazonECSTaskExecutionRolePolicy` attached.

## To add S3 or SES access later

In `infra/environments/staging/ecs-base/main.tf`, set `s3_bucket_arns` and `ses_identity_arns`, then plan, review and apply.

## Part B (planned, not built yet)

The task definitions and the services that actually start the app. Planned settings:

| Setting | Value |
|---|---|
| Launch type and platform | Fargate, `X86_64` (GitHub's runners build x86 images) |
| API | port 8080, 0.5 vCPU and 1 GB in staging |
| Web | port 3000, 0.25 to 0.5 vCPU |
| Health check | `/health`, with a 120 second start grace period (Spring Boot starts slowly) |
| Deploys | circuit breaker with rollback on |
| Network | the private app subnets, no public IP, behind the load balancer |
| Worker | none. Payroll runs inside the API |

Part B waits for the network (the single NAT gateway and the security groups), the load balancer (R-5), the log groups, filled secrets, and a web Dockerfile.

## Cost

The cluster and the roles cost nothing. Cost starts when Fargate tasks run.

## Depends on / used by

- **Used by:** the secrets module attaches the read policy to the execution role. The deploy role (R-3) needs `iam:PassRole` on both roles.
- **Needs from others:** nothing for part A.
