# AWS deployment baseline

This directory defines the selected production target: ECS Fargate in private subnets, an HTTPS Application Load Balancer, encrypted Multi-AZ RDS PostgreSQL, Secrets Manager, Cognito operator login, CloudWatch logs, and SNS-routed alarms. The manually dispatched GitHub production workflow previews the CDK diff, waits for the protected production environment approval, scans the release image, and deploys. Provisioning creates billable AWS resources.

## Required deployment inputs

- AWS account and region, with CDK bootstrap completed.
- A GitHub Actions OIDC provider and separate narrowly scoped IAM roles. Store their ARNs as repository secrets `AWS_PREVIEW_ROLE_ARN` and `AWS_DEPLOY_ROLE_ARN`; do not use static AWS access keys. The preview role is trusted only for this repository's `main` branch and can inspect CloudFormation/CDK changes. The deploy role is trusted only for the `production` GitHub environment and can configure ECR, push/scan images, and deploy the CDK stack.
- Configure repository variables `AWS_REGION`, `DOMAIN_NAME`, `CERTIFICATE_ARN`, `HOSTED_ZONE_ID`, `AUTH_DOMAIN_PREFIX`, and `ALARM_EMAIL`.
- Configure a GitHub environment named `production`, restrict deployments to `main`, and require an authorized reviewer. Estimate and approve the stack's monthly cost before adding reviewers or dispatching deployment.
- A Route 53 hosted zone ID and ACM certificate ARN in the same region, covering the dashboard hostname.
- A globally unique, lowercase Cognito hosted-domain prefix.
- An operations email address for SNS alarm delivery; the recipient must confirm the subscription after deployment.
- A VPC CIDR and an approved monthly cost ceiling.
- The migration sidecar receives the RDS-generated admin credential and provisions a distinct least-privilege application role. The engine container receives only the application credential. The role bootstrap was exercised against local PostgreSQL; verify the same grant path on an RDS test instance before production.
- Worker and operator bearer tokens, generated separately (at least 32 random characters), stored in Secrets Manager. Operators additionally authenticate through Cognito MFA.

## Trust boundaries

The ALB terminates public TLS. The engine's gRPC target group uses HTTP/2 cleartext only inside private subnets; security groups permit that port from the ALB security group only. Workers run in private subnets and use the distinct worker token. Dashboard HTTP is likewise reachable only from the ALB. `DASHBOARD_TRUST_PROXY=true` is safe only while that network restriction is enforced. The engine must not have a public IP or public listener.

## Release procedure

1. Run the `Production deployment` workflow from `main`. Its validation job runs Maven/PostgreSQL tests and synthesizes the stack; the preview job prints the CDK diff.
2. Review that diff and approve the protected `production` environment. The deploy job creates/configures ECR, builds and pushes the current commit-SHA tag, waits for ECR scanning, and fails on high or critical findings before applying the stack.
3. Never use a CDK destroy workflow for production.
4. Deploy with ECS circuit-breaker rollback enabled. Each engine task waits for its non-essential migration container to exit successfully before the engine process starts. The stack rejects mutable/default tags and uses the commit-SHA release tag consistently for engine, migration, and worker containers. Apply backward-compatible database migrations before rolling out code that requires them; remove old schema only in a later release.
5. Check ALB gRPC health, dashboard authentication, CloudWatch alarms, worker leases, and a synthetic workflow before shifting traffic.
6. Confirm the SNS alarm subscription, verify a test notification reaches the on-call inbox, and assign escalation ownership.
7. Follow the backup and restore runbook in the root README; run a restore drill before go-live and on a scheduled cadence.

The stack creates an ALB alias record in the supplied Route 53 hosted zone, but intentionally does not create the ACM certificate. Supply a certificate ARN that already covers the requested hostname.

The CDK package pins its direct dependency versions and checks in a lockfile. CI runs a clean install, TypeScript check, and template synthesis without deploying resources. The database uses the RDS PostgreSQL 16 default minor with automatic minor upgrades; AWS currently lists 16.16 as the latest PostgreSQL 16 release. AWS OIDC trust policies must allow the branch subject for preview and the environment subject for deployment, while limiting repository and branch claims. The workflow depends on GitHub environment protection rules and repository variables/secrets that this repository cannot configure itself.
