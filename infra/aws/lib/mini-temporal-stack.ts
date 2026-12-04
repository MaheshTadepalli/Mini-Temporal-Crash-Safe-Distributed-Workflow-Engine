import * as cdk from 'aws-cdk-lib';
import { Construct } from 'constructs';
import * as ec2 from 'aws-cdk-lib/aws-ec2';
import * as ecs from 'aws-cdk-lib/aws-ecs';
import * as ecr from 'aws-cdk-lib/aws-ecr';
import * as logs from 'aws-cdk-lib/aws-logs';
import * as rds from 'aws-cdk-lib/aws-rds';
import * as secrets from 'aws-cdk-lib/aws-secretsmanager';
import * as elbv2 from 'aws-cdk-lib/aws-elasticloadbalancingv2';
import * as cognito from 'aws-cdk-lib/aws-cognito';
import * as cloudwatch from 'aws-cdk-lib/aws-cloudwatch';
import * as route53 from 'aws-cdk-lib/aws-route53';
import * as sns from 'aws-cdk-lib/aws-sns';
import * as subscriptions from 'aws-cdk-lib/aws-sns-subscriptions';
import * as cloudwatchActions from 'aws-cdk-lib/aws-cloudwatch-actions';

interface MiniTemporalStackProps extends cdk.StackProps {
  domainName?: string;
  certificateArn?: string;
  hostedZoneId?: string;
  authDomainPrefix?: string;
  imageTag?: string;
  alarmEmail?: string;
}

/** Small single-region baseline: managed database, two engine tasks, and independently scaled workers. */
export class MiniTemporalStack extends cdk.Stack {
  constructor(scope: Construct, id: string, props: MiniTemporalStackProps) {
    super(scope, id, props);
    if (!props.domainName || !props.certificateArn || !props.hostedZoneId || !props.authDomainPrefix || !props.imageTag || !props.alarmEmail) {
      throw new Error('Pass domainName, certificateArn, hostedZoneId, a globally unique authDomainPrefix, imageTag, and alarmEmail');
    }
    if (!/^[0-9a-f]{40}$/.test(props.imageTag)) {
      throw new Error('imageTag must be a full lowercase 40-character Git commit SHA so deployments use immutable release tags');
    }

    const vpc = new ec2.Vpc(this, 'Vpc', {
      maxAzs: 2, natGateways: 2,
      subnetConfiguration: [
        { name: 'public', subnetType: ec2.SubnetType.PUBLIC, cidrMask: 24 },
        { name: 'private', subnetType: ec2.SubnetType.PRIVATE_WITH_EGRESS, cidrMask: 20 },
        { name: 'isolated', subnetType: ec2.SubnetType.PRIVATE_ISOLATED, cidrMask: 24 },
      ],
    });
    const dbSg = new ec2.SecurityGroup(this, 'DatabaseSg', { vpc, description: 'Postgres only from engine tasks', allowAllOutbound: false });
    const engineSg = new ec2.SecurityGroup(this, 'EngineSg', { vpc, description: 'Engine ingress only from ALB', allowAllOutbound: false });
    const workerSg = new ec2.SecurityGroup(this, 'WorkerSg', { vpc, description: 'Workers connect only to engine', allowAllOutbound: false });
    const albSg = new ec2.SecurityGroup(this, 'AlbSg', { vpc, allowAllOutbound: false });
    engineSg.addIngressRule(albSg, ec2.Port.tcp(50051), 'gRPC from ALB');
    engineSg.addIngressRule(albSg, ec2.Port.tcp(8080), 'Dashboard from authenticated ALB');
    engineSg.addIngressRule(workerSg, ec2.Port.tcp(50051), 'Worker gRPC from private worker tasks');
    dbSg.addIngressRule(engineSg, ec2.Port.tcp(5432), 'Postgres from engine only');
    albSg.addEgressRule(engineSg, ec2.Port.tcp(50051), 'gRPC target traffic');
    albSg.addEgressRule(engineSg, ec2.Port.tcp(8080), 'Dashboard target traffic');
    engineSg.addEgressRule(dbSg, ec2.Port.tcp(5432), 'Postgres connections');
    workerSg.addEgressRule(engineSg, ec2.Port.tcp(50051), 'Worker gRPC traffic');

    const db = new rds.DatabaseInstance(this, 'Postgres', {
      // Select RDS's current default PostgreSQL 16 minor; RDS currently publishes 16.16.
      engine: rds.DatabaseInstanceEngine.postgres({ version: rds.PostgresEngineVersion.VER_16 }),
      instanceType: ec2.InstanceType.of(ec2.InstanceClass.T4G, ec2.InstanceSize.MEDIUM),
      vpc, vpcSubnets: { subnetType: ec2.SubnetType.PRIVATE_ISOLATED }, securityGroups: [dbSg],
      multiAz: true, allocatedStorage: 100, maxAllocatedStorage: 500,
      storageEncrypted: true, backupRetention: cdk.Duration.days(14),
      deletionProtection: true, publiclyAccessible: false,
      databaseName: 'temporal', credentials: rds.Credentials.fromGeneratedSecret('temporal_admin'),
      cloudwatchLogsExports: ['postgresql'], cloudwatchLogsRetention: logs.RetentionDays.ONE_MONTH,
      autoMinorVersionUpgrade: true, removalPolicy: cdk.RemovalPolicy.SNAPSHOT,
    });
    const workerToken = new secrets.Secret(this, 'WorkerToken', { generateSecretString: { passwordLength: 48, excludePunctuation: true } });
    const operatorToken = new secrets.Secret(this, 'OperatorToken', { generateSecretString: { passwordLength: 48, excludePunctuation: true } });
    const appDbCredentials = new secrets.Secret(this, 'ApplicationDatabaseCredentials', {
      generateSecretString: { secretStringTemplate: JSON.stringify({ username: 'mini_temporal' }), generateStringKey: 'password', passwordLength: 48, excludePunctuation: true },
    });
    const repository = ecr.Repository.fromRepositoryName(this, 'ApplicationImage', 'mini-temporal');
    const cluster = new ecs.Cluster(this, 'Cluster', { vpc, containerInsightsV2: ecs.ContainerInsights.ENABLED });

    const task = new ecs.FargateTaskDefinition(this, 'Task', { cpu: 1024, memoryLimitMiB: 2048 });
    const migrationContainer = task.addContainer('migrator', {
      image: ecs.ContainerImage.fromEcrRepository(repository, props.imageTag), command: ['migrate'],
      essential: false,
      logging: ecs.LogDrivers.awsLogs({ streamPrefix: 'mini-temporal-migrations', logRetention: logs.RetentionDays.ONE_MONTH }),
      environment: { APP_ENV: 'production', DATABASE_URL: `jdbc:postgresql://${db.dbInstanceEndpointAddress}:5432/temporal?sslmode=verify-full&sslrootcert=/app/rds-global-bundle.pem`, DATABASE_USER: 'mini_temporal' },
      secrets: { DATABASE_ADMIN_USER: ecs.Secret.fromSecretsManager(db.secret!, 'username'), DATABASE_ADMIN_PASSWORD: ecs.Secret.fromSecretsManager(db.secret!, 'password'), DATABASE_PASSWORD: ecs.Secret.fromSecretsManager(appDbCredentials, 'password') },
    });
    const container = task.addContainer('engine', {
      image: ecs.ContainerImage.fromEcrRepository(repository, props.imageTag),
      logging: ecs.LogDrivers.awsLogs({ streamPrefix: 'mini-temporal', logRetention: logs.RetentionDays.ONE_MONTH }),
      environment: {
        APP_ENV: 'production', GRPC_TLS: 'false', TRUSTED_TLS_TERMINATION: 'true', DASHBOARD_TRUST_PROXY: 'true', DB_MIGRATE_ON_STARTUP: 'false',
        GRPC_PORT: '50051', HTTP_PORT: '8080', DATABASE_URL: `jdbc:postgresql://${db.dbInstanceEndpointAddress}:5432/temporal?sslmode=verify-full&sslrootcert=/app/rds-global-bundle.pem`,
        DATABASE_USER: 'mini_temporal',
      },
      secrets: { DATABASE_PASSWORD: ecs.Secret.fromSecretsManager(appDbCredentials, 'password'), ENGINE_WORKER_TOKEN: ecs.Secret.fromSecretsManager(workerToken), ENGINE_OPERATOR_TOKEN: ecs.Secret.fromSecretsManager(operatorToken) },
      healthCheck: { command: ['CMD', 'java', '-cp', '/app/mini-temporal.jar', 'mini.temporal.HealthProbe'], interval: cdk.Duration.seconds(10), timeout: cdk.Duration.seconds(4), retries: 3, startPeriod: cdk.Duration.seconds(45) },
      stopTimeout: cdk.Duration.seconds(30),
    });
    container.addContainerDependencies({ container: migrationContainer, condition: ecs.ContainerDependencyCondition.SUCCESS });
    container.addPortMappings({ containerPort: 50051 }, { containerPort: 8080 });
    const service = new ecs.FargateService(this, 'EngineService', {
      cluster, taskDefinition: task, desiredCount: 2, minHealthyPercent: 100, maxHealthyPercent: 200,
      assignPublicIp: false, securityGroups: [engineSg], vpcSubnets: { subnetType: ec2.SubnetType.PRIVATE_WITH_EGRESS },
      circuitBreaker: { rollback: true }, enableExecuteCommand: false,
    });
    const workerTask = new ecs.FargateTaskDefinition(this, 'WorkerTask', { cpu: 512, memoryLimitMiB: 1024 });
    workerTask.addContainer('worker', {
      image: ecs.ContainerImage.fromEcrRepository(repository, props.imageTag), command: ['worker'],
      environment: { APP_ENV: 'production', ENGINE_HOST: 'engine.internal', ENGINE_PORT: '50051' },
      secrets: { ENGINE_WORKER_TOKEN: ecs.Secret.fromSecretsManager(workerToken) },
      logging: ecs.LogDrivers.awsLogs({ streamPrefix: 'mini-temporal-worker', logRetention: logs.RetentionDays.ONE_MONTH }),
    });
    // Service discovery keeps workers on private gRPC; worker autoscaling can be configured after a workload baseline.
    const namespace = new cdk.aws_servicediscovery.PrivateDnsNamespace(this, 'Namespace', { name: 'internal', vpc });
    service.enableCloudMap({ name: 'engine', cloudMapNamespace: namespace, dnsRecordType: cdk.aws_servicediscovery.DnsRecordType.A });
    new ecs.FargateService(this, 'WorkerService', {
      cluster, taskDefinition: workerTask, desiredCount: 2, minHealthyPercent: 100, maxHealthyPercent: 200,
      assignPublicIp: false, securityGroups: [workerSg], vpcSubnets: { subnetType: ec2.SubnetType.PRIVATE_WITH_EGRESS },
      circuitBreaker: { rollback: true }, enableExecuteCommand: false,
    });

    const pool = new cognito.UserPool(this, 'Operators', { selfSignUpEnabled: false, signInAliases: { email: true }, mfa: cognito.Mfa.REQUIRED, passwordPolicy: { minLength: 14, requireDigits: true, requireLowercase: true, requireSymbols: true, requireUppercase: true } });
    const client = pool.addClient('DashboardClient', { generateSecret: true, oAuth: { flows: { authorizationCodeGrant: true }, scopes: [cognito.OAuthScope.OPENID, cognito.OAuthScope.EMAIL], callbackUrls: [`https://${props.domainName}/oauth2/idpresponse`] } });
    const domain = pool.addDomain('AuthDomain', { cognitoDomain: { domainPrefix: props.authDomainPrefix } });
    const alb = new elbv2.ApplicationLoadBalancer(this, 'LoadBalancer', { vpc, internetFacing: true, securityGroup: albSg, vpcSubnets: { subnetType: ec2.SubnetType.PUBLIC } });
    new route53.CfnRecordSet(this, 'DashboardDns', {
      hostedZoneId: props.hostedZoneId, name: props.domainName, type: 'A',
      aliasTarget: { dnsName: alb.loadBalancerDnsName, hostedZoneId: alb.loadBalancerCanonicalHostedZoneId, evaluateTargetHealth: true },
    });
    const dashboardTargets = new elbv2.ApplicationTargetGroup(this, 'DashboardTargets', {
      vpc, port: 8080, protocol: elbv2.ApplicationProtocol.HTTP,
      targets: [service.loadBalancerTarget({ containerName: 'engine', containerPort: 8080 })],
      healthCheck: { protocol: elbv2.Protocol.HTTP, path: '/readyz', healthyHttpCodes: '200' },
    });
    const cognitoBaseUrl = domain.baseUrl();
    const oidcIssuer = `https://cognito-idp.${cdk.Stack.of(this).region}.amazonaws.com/${pool.userPoolId}`;
    const listener = alb.addListener('Https', { port: 443, certificates: [elbv2.ListenerCertificate.fromArn(props.certificateArn)], open: true,
      defaultAction: elbv2.ListenerAction.authenticateOidc({
        issuer: oidcIssuer,
        authorizationEndpoint: `${cognitoBaseUrl}/oauth2/authorize`,
        tokenEndpoint: `${cognitoBaseUrl}/oauth2/token`,
        userInfoEndpoint: `${cognitoBaseUrl}/oauth2/userInfo`,
        clientId: client.userPoolClientId,
        clientSecret: client.userPoolClientSecret,
        scope: 'openid email',
        next: elbv2.ListenerAction.forward([dashboardTargets]),
      }) });
    const grpcTargets = new elbv2.ApplicationTargetGroup(this, 'GrpcTargets', {
      vpc, port: 50051, protocol: elbv2.ApplicationProtocol.HTTP,
      protocolVersion: elbv2.ApplicationProtocolVersion.GRPC,
      targets: [service.loadBalancerTarget({ containerName: 'engine', containerPort: 50051 })],
      healthCheck: { protocol: elbv2.Protocol.HTTP, path: '/grpc.health.v1.Health/Check', healthyGrpcCodes: '0' },
    });
    listener.addTargetGroups('Grpc', { priority: 10,
      conditions: [elbv2.ListenerCondition.pathPatterns(['/minitemporal.Engine/*'])], targetGroups: [grpcTargets] });

    const alarmTopic = new sns.Topic(this, 'OperationsAlarmTopic', { displayName: 'Mini-Temporal production alarms' });
    alarmTopic.addSubscription(new subscriptions.EmailSubscription(props.alarmEmail));
    const alarmAction = new cloudwatchActions.SnsAction(alarmTopic);
    new cloudwatch.Alarm(this, 'DatabaseCpuAlarm', { metric: db.metricCPUUtilization(), threshold: 80, evaluationPeriods: 3, alarmDescription: 'RDS CPU sustained above 80%' }).addAlarmAction(alarmAction);
    new cloudwatch.Alarm(this, 'DatabaseStorageAlarm', { metric: db.metricFreeStorageSpace(), threshold: 10 * 1024 * 1024 * 1024, comparisonOperator: cloudwatch.ComparisonOperator.LESS_THAN_THRESHOLD, evaluationPeriods: 1, alarmDescription: 'RDS free storage below 10 GiB' }).addAlarmAction(alarmAction);
    new cloudwatch.Alarm(this, 'EngineTaskCountAlarm', { metric: service.metric('RunningTaskCount'), threshold: 2, comparisonOperator: cloudwatch.ComparisonOperator.LESS_THAN_THRESHOLD, evaluationPeriods: 2, alarmDescription: 'Fewer than two engine tasks are healthy' }).addAlarmAction(alarmAction);
    new cdk.CfnOutput(this, 'DashboardUrl', { value: `https://${props.domainName}` });
    new cdk.CfnOutput(this, 'LoadBalancerDns', { value: alb.loadBalancerDnsName });
  }
}
