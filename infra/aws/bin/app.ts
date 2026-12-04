import * as cdk from 'aws-cdk-lib';
import { MiniTemporalStack } from '../lib/mini-temporal-stack';

const app = new cdk.App();
new MiniTemporalStack(app, 'MiniTemporalProduction', {
  env: { account: process.env.CDK_DEFAULT_ACCOUNT, region: process.env.CDK_DEFAULT_REGION },
  domainName: app.node.tryGetContext('domainName'),
  certificateArn: app.node.tryGetContext('certificateArn'),
  hostedZoneId: app.node.tryGetContext('hostedZoneId'),
  authDomainPrefix: app.node.tryGetContext('authDomainPrefix'),
  imageTag: app.node.tryGetContext('imageTag'),
  alarmEmail: app.node.tryGetContext('alarmEmail'),
});
