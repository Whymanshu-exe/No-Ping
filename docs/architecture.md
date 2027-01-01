# Architecture

## Overview

No-Ping has two runtime paths:

1. **API path (implemented):** React console -> Spring Boot API -> DynamoDB.
2. **Delivery path (partially implemented):** Spring Boot API -> SNS topic -> SQS queues -> Lambda workers -> DynamoDB/SES.

The repository contains backend, frontend, and worker code. AWS infrastructure wiring (SNS topic/subscriptions/queues/Lambda/event mappings/IAM) is not defined in Terraform in this repo.

## Architecture Diagram

```mermaid
flowchart TB
    subgraph Client
        Browser[User Browser]
        FE[React/Vite Console]
        Browser --> FE
    end

    subgraph Backend
        API[Spring Boot API\nNotificationController / NotificationService]
        SNSPub[SNSService.publishNotification]
        Repo[NotificationRepository]
        API --> Repo
        API --> SNSPub
    end

    subgraph AWS
        DDB[(DynamoDB\nNotification table\nGSIs: RecipientIndex, StatusIndex)]
        SNS[SNS Topic\nnotification-events]
        SQSE[SQS Email Queue]
        SQSS[SQS SMS Queue]
        SQSI[SQS In-App Queue]
        LE[Email Lambda]
        LS[SMS Lambda]
        LI[In-App Lambda]
        SES[Amazon SES]
    end

    FE -->|REST /api/notifications| API
    Repo <--> DDB
    SNSPub -->|Publish JSON message| SNS
    SNS -->|Fanout| SQSE
    SNS -->|Fanout| SQSS
    SNS -->|Fanout| SQSI
    SQSE -->|SQS event| LE
    SQSS -->|SQS event| LS
    SQSI -->|SQS event| LI
    LE -->|Conditional claim/update| DDB
    LS -->|Conditional claim/update| DDB
    LI -->|Conditional claim/update| DDB
    LE -->|SendEmail| SES
```

## Components

### Frontend (`frontend/`)
- React 18 + Vite console.
- Calls `/api/notifications` endpoints (Vite proxies `/api` to `http://localhost:8080` in dev).
- Supports queue/status filtering, recipient/ID lookup, create, inspect, status transitions, delete.

### Backend (`backend/`)
- `NotificationController`: REST endpoints under `/api/notifications`.
- `NotificationService`: validates business flow, creates `PENDING` records, enforces status state machine, maps entities to responses.
- `NotificationRepository`: DynamoDB CRUD/query operations using AWS SDK v2.
- `SNSService`: publishes serialized notification JSON to SNS topic.
- `DynamoDBConfig`/`SNSConfig`: AWS client configuration.

### Lambda workers (`lambda-workers/`)
- `EmailNotificationHandler`: consumes SQS, claims notification, sends via SES, marks `SENT`/`FAILED` (or keeps `PROCESSING` on uncertain non-4xx SES errors).
- `SmsNotificationHandler`: consumes SQS, claims notification, marks `FAILED` because no SMS provider is configured.
- `InAppNotificationHandler`: consumes SQS, claims notification, marks `SENT` (record in DynamoDB represents in-app delivery).

## Data Model

DynamoDB table: `Notification` (partition key `id`).

| Field | Type | Notes |
| --- | --- | --- |
| `id` | String (UUID) | Partition key |
| `recipient` | String | Recipient address/identifier |
| `channel` | String | `EMAIL`, `SMS`, `IN_APP` |
| `subject` | String | Optional |
| `message` | String | Required |
| `status` | String | `PENDING`, `PROCESSING`, `SENT`, `FAILED` |
| `createdAt` | String | ISO local date-time |

GSIs:
- `RecipientIndex` (`recipient` HASH)
- `StatusIndex` (`status` HASH)

## Status Lifecycle

```mermaid
stateDiagram-v2
    [*] --> PENDING: POST /api/notifications
    PENDING --> PROCESSING: worker claim / API PATCH
    PROCESSING --> SENT: delivery success
    PROCESSING --> FAILED: delivery failure
    FAILED --> PROCESSING: retry
    SENT --> [*]
```

## SNS Fanout

When a notification is created, the backend publishes one SNS message containing the notification JSON:

- Publisher: `SNSService.publishNotification(Notification)`
- Destination: configured `aws.sns.topic-arn`
- Payload: serialized notification object (id, recipient, channel, subject, message, status, createdAt)
- Message attributes: none added by code

Fanout pattern (intended deployment):
- SNS topic has multiple SQS subscriptions (email, SMS, in-app queues).
- SNS delivers a copy of the message to each subscribed queue.
- Each queue triggers its channel Lambda worker.
- Workers defensively validate `channel` before processing.

This repo does not include IaC for SNS subscriptions/filter policies/queues.

## SQS -> Lambda Consumption

Workers use AWS Lambda's SQS trigger model with partial batch response:

- Handler signature: `RequestHandler<SQSEvent, SQSBatchResponse>`
- For each record:
  - parse body as JSON;
  - if SNS envelope, parse inner `Message`;
  - validate required fields and channel;
  - claim notification in DynamoDB with conditional update (`PENDING|FAILED -> PROCESSING`);
  - perform channel action and write final status.
- Failures are reported per message (`batchItemFailures`) so successful records are not retried unnecessarily.

### Idempotency / Safety Notes

- Conditional DynamoDB update prevents two workers from claiming the same `PENDING/FAILED` record.
- Email worker avoids marking `FAILED` on uncertain non-4xx SES errors to reduce duplicate-send risk; it leaves status as `PROCESSING` and throws for retry/inspection.
- SMS worker has no real provider; it marks claimed messages `FAILED`.
- In-app worker marks claimed messages `SENT`; it also handles a `PROCESSING` recovery case by marking `SENT`.

## Scope / Deployment Reality

- Terraform is a placeholder (`infra/terraform/main.tf` is empty).
- No screenshots are committed; see `docs/screenshots/README.md`.
- No auth, multi-tenancy, DLQ/redrive config, outbox, or production monitoring/runbooks are included.
