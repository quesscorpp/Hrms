# Secrets Manager: app secrets (R-7)

## What it is

The app needs a database password, a login signing key and a Redis address. These must never be written in code or Terraform. AWS Secrets Manager stores them, and ECS passes them to the container as environment variables when the task starts.

Terraform creates the **secrets themselves, empty**. Their **values** are set separately with the AWS CLI.

## The secrets

| Secret name | The app reads it as | Set by |
|---|---|---|
| `hrms/<env>/jwt-secret` | `JWT_SECRET` | DevOps, a random key made at setup |
| `hrms/<env>/db-url` | `DB_URL` | After the database exists |
| `hrms/<env>/db-username` | `DB_USERNAME` | After the database exists |
| `hrms/<env>/db-password` | `DB_PASSWORD` | After the database exists |
| `hrms/<env>/redis-url` | `REDIS_URL` | After Redis exists |
| `hrms/<env>/sentry-dsn` | `SENTRY_DSN` | Created outside this module (monitoring) |

## Why it is set up this way

| Decision | Why |
|---|---|
| **Terraform makes empty secrets, the CLI sets values** | Terraform state is stored in S3. A value written in Terraform would also be written in the state. Keeping values out of Terraform keeps them out of state and out of Git. |
| **JWT key is random, 48 bytes, base64 (64 characters)** | Strong, and no one has to invent or know it. Each environment gets its own key. Changing it later signs every user out. |
| **Exact secrets in the read permission, not a wildcard** | The app's role can read only the secrets it needs. Any other secret under the same prefix, such as an admin credential, stays unreadable. |
| **Application database user, not the master user** | If the app is ever compromised, the attacker does not get full control of the database. |
| **7-day recovery window** | A deleted secret can be restored for 7 days. |
| **Read permission is off until the role exists** | The module attaches it only when `execution_role_name` is set, which happens after R-4. |

## Where the code is

- `infra/modules/secrets`: the secrets, and the optional read policy. Variables: `env`, `secret_names`, `extra_secret_names` (secrets owned elsewhere, default `sentry-dsn`), `execution_role_name`, `region`.
- `infra/environments/staging/secrets`: the staging use of the module, with `execution_role_name = "hrms-staging-ecs-execution"`.

## How to set or change a value

Use single quotes in PowerShell, so characters such as `$` and `&` are not treated as code:

```
aws secretsmanager put-secret-value --region ap-south-1 --secret-id hrms/staging/db-username --secret-string '<value>'
```
To generate the JWT key:

```
$bytes = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$jwt = [Convert]::ToBase64String($bytes)
aws secretsmanager put-secret-value --region ap-south-1 --secret-id hrms/staging/jwt-secret --secret-string $jwt
Remove-Variable jwt, bytes
```
**Never** paste a value in chat, in a pull request, in Terraform or in a screenshot. If one is exposed, change it right away with the same command.

## How to check a secret without showing it

```
aws secretsmanager get-secret-value --region ap-south-1 --secret-id hrms/staging/jwt-secret --query "length(SecretString)" --output text
```
Print the length only for passwords and keys.

## What happens if a secret is empty

An ECS task cannot start while a secret it references has no value. Fill all of them before the ECS services run.

## Cost

About $0.40 per secret per month (an estimate), plus a small charge per 10,000 reads.

## Depends on / used by

- **Needs:** the database and Redis addresses, user and password (for the empty secrets), and the execution role from R-4 (for the read permission).
- **Used by:** the ECS task definitions (R-4 part B) reference these secrets by ARN.
