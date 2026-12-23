# ECR: container image storage (R-1)

## What it is

Amazon ECR stores the Docker images that ECS runs. This component creates two private repositories:

| Repository | Holds |
|---|---|
| `hrms-api` | The Spring Boot backend image |
| `hrms-web` | The Next.js frontend image |

## Why it is set up this way

| Setting | Why |
|---|---|
| **Immutable tags** | A tag can never be overwritten. A deploy tag such as a commit SHA always means the same image, so a rollback is exact. It also means a fixed tag like `latest` cannot be reused. |
| **Scan on push** | Every pushed image is scanned for known vulnerabilities, with no extra step. |
| **Keep the last 20 images** | Old images expire on their own, which keeps storage cost small. |
| **AES256 encryption** | Images are encrypted at rest, at no cost. |
| **Two repositories, not one** | The API and the web app are built and deployed separately. |

## Where the code is

- `infra/modules/ecr`: the repositories and the lifecycle rule. The list of names is a variable (`repositories`).
- `infra/environments/staging/ecr`: the staging use of the module, with its own state.

## How to check it

```
cd infra/environments/staging/ecr
terraform init
terraform plan
```
Expected: `No changes`.

## How to push an image by hand (Windows)

Docker Desktop on Windows can fail to log in when the password is piped from PowerShell. Use `cmd`:

```
$reg = "<account-id>.dkr.ecr.ap-south-1.amazonaws.com"
cmd /c "aws ecr get-login-password --region ap-south-1 | docker login --username AWS --password-stdin $reg"
docker tag <local-image>:<tag> $reg/hrms-api:<tag>
docker push $reg/hrms-api:<tag>
```
Use a new tag each time. Because tags are immutable, pushing the same tag again is refused.

## Scan results

ECR scans an image once per 24 hours. To read the findings, use the image digest:

```
aws ecr describe-image-scan-findings --region ap-south-1 --repository-name hrms-api --image-id imageTag=<tag> --query imageScanFindings.findingSeverityCounts
```
The team still has to decide which severity blocks a deploy.

## Cost

Storage is billed per GB-month for the images kept, so the last-20 rule keeps it small. Data transfer within the same region is free.

## Depends on / used by

- **Used by:** the deploy workflow (R-3) pushes here, and the ECS services (R-4 part B) pull from here.
- **Needs from others:** nothing.
