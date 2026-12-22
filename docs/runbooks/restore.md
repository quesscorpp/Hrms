# HRMS — AWS Backup, Disaster Recovery & Restore Runbook

**Environment:** Staging
**Primary AWS Region:** Mumbai (`ap-south-1`)
**DR AWS Region:** Singapore (`ap-southeast-1`)
**Database:** `hrms-postgres-db`
**Service:** AWS Backup
**Status:** Backup and cross-region copy verified; restore drill pending
**Owner:** Data, Storage, Observability & Compliance

---

## 1. Purpose

This runbook documents the backup, disaster recovery, and database restoration procedure for the HRMS staging PostgreSQL database.

Objectives:

- Maintain daily RDS backups.
- Retain recovery points for 35 days.
- Copy backups from Mumbai to Singapore.
- Encrypt backup recovery points using regional KMS keys.
- Provide a documented procedure for restoring the database.
- Verify database availability and data integrity after restoration.

## 2. Architecture

| Component        | Mumbai — Primary            | Singapore — DR                         |
| ---------------- | --------------------------- | -------------------------------------- |
| AWS Region       | `ap-south-1`                | `ap-southeast-1`                       |
| Backup vault     | `hrms-staging-backup-vault` | `hrms-staging-backup-vault-dr`         |
| KMS alias        | `alias/hrms-staging-backup` | `alias/hrms-staging-backup`            |
| Backup retention | 35 days                     | 35 days                                |
| Database         | `hrms-postgres-db`          | Restored temporarily during DR testing |

**Backup flow:**

1. AWS Backup takes a scheduled backup of the HRMS RDS database.
2. The recovery point is stored in the Mumbai backup vault.
3. AWS Backup copies the recovery point to the Singapore backup vault.
4. The destination recovery point is encrypted using the Singapore KMS key.
5. The recovery point remains available for restoration according to its lifecycle.

## 3. Backup configuration

| Setting           | Configured value                |
| ----------------- | ------------------------------- |
| Backup plan       | `hrms-staging-rds-daily-backup` |
| Backup rule       | `hrms-staging-rds-daily`        |
| Schedule          | Daily at 16:00 UTC              |
| Local time        | 21:30 IST                       |
| Source vault      | `hrms-staging-backup-vault`     |
| Destination vault | `hrms-staging-backup-vault-dr`  |
| Source retention  | 35 days                         |
| Copy retention    | 35 days                         |
| Backup selection  | `hrms-postgres-db`              |
| Backup role       | `hrms-staging-aws-backup-role`  |

### Encryption

- Mumbai backup vault uses its dedicated customer-managed KMS key.
- Singapore backup vault uses a separate regional customer-managed KMS key.
- Both KMS keys have automatic rotation enabled.
- The original RDS database is also encrypted.

**Important:** Never delete, disable, or schedule deletion of these KMS keys while recovery points depend on them.

## 4. Deployed AWS resources

### Mumbai

- Backup vault: `hrms-staging-backup-vault`
- KMS alias: `alias/hrms-staging-backup`
- Backup plan: `hrms-staging-rds-daily-backup`
- IAM role: `hrms-staging-aws-backup-role`

### Singapore

- Backup vault: `hrms-staging-backup-vault-dr`
- KMS alias: `alias/hrms-staging-backup`
- Vault Lock: Governance mode
- Minimum retention: 35 days
- Maximum retention: 365 days

Vault Lock is configured in Governance mode. Compliance mode has not been enabled.

## 5. Verified backup evidence

### Mumbai backup

**Backup job ID:**

`59a5e630-1aa5-4e3c-90fc-1ee3a184ad7c`

**Recovery point:**

`arn:aws:rds:ap-south-1:056816919054:snapshot:awsbackup:job-59a5e630-1aa5-4e3c-90fc-1ee3a184ad7c`

Verified:

- Backup job status: COMPLETED
- Completion progress: 100%
- RDS snapshot status: available
- Snapshot encryption: enabled

### Singapore cross-region copy

**Copy job ID:**

`d7348c21-c834-4ed5-9d0b-ecb724e33afd`

**Destination recovery point:**

`arn:aws:rds:ap-southeast-1:056816919054:snapshot:awsbackup:copyjob-d7348c21-c834-4ed5-9d0b-ecb724e33afd`

Verified:

- Copy job status: COMPLETED
- Destination recovery point status: COMPLETED
- RDS snapshot status: available
- Snapshot encryption: enabled
- Destination KMS key: Singapore backup KMS key
- Lifecycle retention: 35 days
- Source region: `ap-south-1`

**Result:** Initial backup and cross-region copy were successfully verified.

## 6. Restore prerequisites

Before starting a restore:

1. Obtain approval from Praveen for the restore drill.
2. Coordinate the Singapore DR network with Julius.
3. Obtain the approved Singapore VPC ID.
4. Obtain approved private subnet IDs.
5. Obtain the approved database security group.
6. Confirm the database subnet group is available.
7. Confirm permissions for AWS Backup and RDS restoration.
8. Confirm the selected recovery point is available.
9. Confirm the destination KMS key is enabled.
10. Confirm the temporary restored database name and testing window.

**Network warning:** The Singapore environment previously had no HRMS DB subnet group. Do not use the default VPC for the restore. Use only the project-approved private networking provided by Julius.

## 7. Restore procedure — Mumbai

1. Open AWS Console.
2. Navigate to AWS Backup.
3. Select Backup vaults.
4. Open `hrms-staging-backup-vault`.
5. Select the appropriate RDS recovery point.
6. Choose Restore.
7. Select a new temporary DB instance identifier.
8. Configure the approved DB instance class.
9. Select the approved VPC, private DB subnet group, and security group.
10. Keep public accessibility disabled.
11. Confirm encryption and KMS configuration.
12. Review the restore configuration.
13. Start the restore job after approval.
14. Monitor the restore job until it completes.
15. Verify the restored RDS instance reaches `available`.

## 8. Restore procedure — Singapore DR

1. Open AWS Console.
2. Switch region to `ap-southeast-1`.
3. Navigate to AWS Backup.
4. Open `hrms-staging-backup-vault-dr`.
5. Locate the verified cross-region recovery point.
6. Confirm its status is `COMPLETED`.
7. Select Restore.
8. Enter a unique temporary DB instance identifier.
9. Configure the approved Singapore private DB subnet group.
10. Attach the approved database security group.
11. Keep public accessibility disabled.
12. Confirm the destination KMS encryption key.
13. Review the restore settings.
14. Start the restore job after approval.
15. Monitor the job until completion.
16. Verify the restored database reaches `available`.

**Important:** Restoring creates a new RDS resource and incurs additional charges. Do not start a restore without approval.

## 9. Post-restore validation

After restoration, verify the following:

| Validation               | Expected result                        |
| ------------------------ | -------------------------------------- |
| RDS instance status      | Available                              |
| Encryption               | Enabled                                |
| Public accessibility     | Disabled                               |
| VPC                      | Approved project VPC                   |
| Subnet                   | Private database subnet                |
| Security group           | Approved DB security group             |
| Database connectivity    | Successful from approved test location |
| Database schema          | Expected schema present                |
| Tables                   | Expected tables present                |
| Sample records           | Verified                               |
| Application connectivity | Successful, if included in test scope  |

Do not use production credentials or expose database passwords in logs, screenshots, or Git.

## 10. AWS CLI verification commands

Check the backup plan:

```powershell
aws backup list-backup-plans `
  --region ap-south-1
```

Check Mumbai recovery points:

```powershell
aws backup list-recovery-points-by-backup-vault `
  --backup-vault-name hrms-staging-backup-vault `
  --region ap-south-1
```

Check Singapore recovery points:

```powershell
aws backup list-recovery-points-by-backup-vault `
  --backup-vault-name hrms-staging-backup-vault-dr `
  --region ap-southeast-1
```

Check backup jobs:

```powershell
aws backup list-backup-jobs `
  --region ap-south-1
```

Check copy jobs:

```powershell
aws backup list-copy-jobs `
  --region ap-south-1
```

Check RDS snapshots in Singapore:

```powershell
aws rds describe-db-snapshots `
  --region ap-southeast-1 `
  --query "DBSnapshots[].{Snapshot:DBSnapshotIdentifier,Status:Status,Encrypted:Encrypted,KmsKeyId:KmsKeyId}" `
  --output table
```

These commands are read-only verification commands.

## 11. Cleanup after restore testing

After successful validation:

1. Record the restore job ID.
2. Record the restored DB identifier.
3. Record the restoration start and completion times.
4. Record validation results.
5. Obtain approval for temporary database cleanup.
6. Take a final decision on whether the restored database must be retained.
7. Delete only the approved temporary RDS instance.
8. Confirm the original production/staging RDS database remains unaffected.
9. Confirm the original backup recovery points remain available.
10. Update this runbook with the final test evidence.

Never delete the original database or recovery points as part of a routine restore drill.

## 12. Restore drill evidence

| Field                    | Status    |
| ------------------------ | --------- |
| Initial Mumbai backup    | COMPLETED |
| Singapore copy           | COMPLETED |
| Mumbai recovery point    | Available |
| Singapore recovery point | Available |
| Encryption verification  | Passed    |
| Restore drill            | Pending   |
| Restored DB identifier   | Pending   |
| Restore job ID           | Pending   |
| Restore duration         | Pending   |
| Data validation          | Pending   |
| Temporary DB cleanup     | Pending   |
| Final approval           | Pending   |

## 13. Incident and escalation procedure

If a backup or restore fails:

1. Record the AWS Backup job ID.
2. Capture the error message without exposing credentials.
3. Check the backup vault and recovery point status.
4. Check KMS key availability and permissions.
5. Check the approved DB subnet group and security group.
6. Coordinate KMS/IAM issues with Julius.
7. Coordinate network issues with Julius.
8. Coordinate database and application validation with Rahul and Naresh.
9. Escalate approval and recovery decisions to Praveen.

**Current conclusion:** The AWS Backup infrastructure and initial cross-region recovery point are deployed and verified. The restore drill and final operational sign-off remain outstanding.

---

**Document owner:** Data, Storage, Observability & Compliance Lead
**Project:** HRMS
**Environment:** Staging
**Last updated:** 22 December 2026




