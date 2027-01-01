# No-Ping

No-Ping is a small notification console and backend for creating notifications, tracking their lifecycle, and dispatching them through AWS messaging services.

## What Is Implemented

- **Backend (`backend/`)**: Spring Boot REST API for creating, listing, querying, updating, and deleting notifications in DynamoDB. On create, it stores a `PENDING` notification and publishes the notification payload to an SNS topic.
- **Frontend (`frontend/`)**: React/Vite operations console for viewing notifications, filtering by status/recipient/ID, creating notifications, inspecting details, and triggering status actions through the API.
- **Lambda workers (`lambda-workers/`)**: SQS-triggered Java Lambda handlers for `EMAIL`, `SMS`, and `IN_APP` channels. Workers claim notifications in DynamoDB and update status based on delivery outcome.
- **Infra (`infra/terraform/`)**: placeholder only (`main.tf` is empty).

## Architecture

```mermaid
flowchart LR
    U[User] --> FE[React Console\nfrontend/]
    FE -->|HTTP /api/notifications| API[Spring Boot API\nbackend/]

    API -->|Put/Get/Update/Query| DDB[(DynamoDB\nNotification table)]
    API -->|Publish notification JSON| SNS[SNS Topic\nnotification-events]

    SNS -->|fanout subscription| QEmail[SQS queue: email]
    SNS -->|fanout subscription| QSms[SQS queue: sms]
    SNS -->|fanout subscription| QInApp[SQS queue: in-app]

    QEmail --> LEmail[Lambda\nEmail worker]
    QSms --> LSms[Lambda\nSMS worker]
    QInApp --> LInApp[Lambda\nIn-app worker]

    LEmail -->|claim/update status| DDB
    LSms -->|claim/update status| DDB
    LInApp -->|claim/update status| DDB
    LEmail -->|send email| SES[Amazon SES]
```

### Runtime Flow

1. The console (or any client) calls `POST /api/notifications`.
2. The backend validates the request, creates a notification with status `PENDING`, saves it to DynamoDB, and publishes the serialized notification to SNS.
3. SNS fans out the message to channel-specific SQS subscriptions/queues (deployment wiring).
4. A Lambda worker consumes SQS messages, parses the SNS envelope, validates the payload, and conditionally claims the record in DynamoDB (`PENDING`/`FAILED` -> `PROCESSING`).
5. The worker performs the channel action and writes the final status (`SENT` or `FAILED`) back to DynamoDB. The frontend reads status via the API.

## Technology Stack

| Area | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2.1, Spring Web, Spring Validation |
| Data | Amazon DynamoDB (AWS SDK v2) |
| Messaging | Amazon SNS (publish), Amazon SQS (worker trigger) |
| Workers | AWS Lambda Java 21, AWS Lambda SQS events, Jackson |
| Email delivery | Amazon SES v2 (email worker) |
| Frontend | React 18, Vite 6 |
| Build tools | Maven (backend/workers), npm (frontend) |
| IaC | Terraform placeholder (`infra/terraform`) |

## AWS Services Used

| Service | How it is used in this project |
| --- | --- |
| DynamoDB | Stores notification records (`Notification` table) and supports lookup by `id`, `recipient` (GSI), and `status` (GSI). Workers also use conditional updates for claiming/updating status. |
| SNS | Backend publishes the created notification JSON to a topic (`aws.sns.topic-arn`). |
| SQS | Intended per-channel delivery queues subscribed to the SNS topic; Lambda workers consume `SQSEvent` records. |
| Lambda | Channel workers (`email-worker`, `sms-worker`, `inapp-worker`) process SQS messages. |
| SES | Email worker sends mail via SES v2 (`SES_FROM_EMAIL`). |
| IAM / CloudWatch | Expected for Lambda execution permissions and logs in AWS deployment (not defined in this repo's Terraform). |

## SNS Fanout

The backend publish path is intentionally simple:

```java
PublishRequest request = PublishRequest.builder()
        .topicArn(topicArn)
        .message(objectMapper.writeValueAsString(notification))
        .build();
snsClient.publish(request);
```

- The backend publishes the **full notification JSON** as the SNS message body.
- No SNS message attributes are added by the current code.
- **Fanout** is achieved by subscribing multiple SQS queues to the same SNS topic (one queue per channel). Each subscription receives a copy of the published message.
- Channel-specific routing/filter policy is an infrastructure concern; this repository does not contain Terraform/IaC for the topic, subscriptions, filters, or queues. The worker handlers still validate the `channel` field defensively.

## How Lambda Consumes SQS Messages

All workers implement `RequestHandler<SQSEvent, SQSBatchResponse>` and use partial batch failure reporting:

1. **Batch handling**: iterate SQS records; on per-record exception, log and add the record's `messageId` to `SQSBatchResponse` failures (so only failed records are retried by SQS/Lambda).
2. **Envelope parsing**: parse record body JSON. If it looks like an SNS envelope (`Message` field present), parse the inner `Message` string as the notification payload.
3. **Validation**: require `id`, `recipient`, `message` (and `subject` for email), validate UUID, and ensure `channel` matches the worker.
4. **Claim**: DynamoDB conditional update sets status to `PROCESSING` only when current status is `PENDING` or `FAILED`. This prevents duplicate processing.
5. **Channel action / status update**:
   - **Email**: send via SES. On success mark `SENT`. On SES 4xx mark `FAILED`. On other delivery errors keep `PROCESSING` and throw (to avoid duplicate send) so SQS can retry.
   - **SMS**: no provider integration; marks notification `FAILED` and logs.
   - **In-app**: marks `SENT` (DynamoDB record is the in-app notification). If already `PROCESSING`, it attempts recovery to `SENT`.
6. **Idempotency guard**: if status is already `SENT`/`PROCESSING` (or recovered per worker rules), the worker skips re-sending.

## API Documentation

Base path: `/api/notifications` (frontend dev server proxies `/api` to `http://localhost:8080`).

| Method | Endpoint | Description | Success |
| --- | --- | --- | --- |
| `POST` | `/api/notifications` | Create notification (`PENDING`, publishes to SNS) | `201 Created` |
| `GET` | `/api/notifications` | List notifications (DynamoDB scan) | `200 OK` |
| `GET` | `/api/notifications/{id}` | Get by UUID | `200 OK` |
| `GET` | `/api/notifications/recipient/{recipient}` | Query by exact recipient | `200 OK` |
| `GET` | `/api/notifications/status/{status}` | Query by status | `200 OK` |
| `PATCH` | `/api/notifications/{id}/status?status={status}` | Transition status | `200 OK` |
| `DELETE` | `/api/notifications/{id}` | Delete by UUID | `204 No Content` |

### Create Request

```json
{
  "recipient": "user@example.com",
  "channel": "EMAIL",
  "subject": "Welcome",
  "message": "Thanks for signing up."
}
```

Validation:
- `recipient`: required, non-blank
- `channel`: required, one of `EMAIL | SMS | IN_APP`
- `subject`: optional, max 150 chars
- `message`: required, non-blank

### Response

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "recipient": "user@example.com",
  "channel": "EMAIL",
  "subject": "Welcome",
  "message": "Thanks for signing up.",
  "status": "PENDING",
  "createdAt": "2026-12-30T21:00:00.123456"
}
```

### Status Transitions

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING
    PROCESSING --> SENT
    PROCESSING --> FAILED
    FAILED --> PROCESSING: retry
    SENT --> [*]
```

Invalid transitions return `409 Conflict`.

### Errors

| Status | When | Body |
| --- | --- | --- |
| `400` | Validation failure | `{ "<field>": "<message>" }` |
| `404` | Notification not found | `{ "error": "Notification not found" }` |
| `409` | Invalid status transition | `{ "error": "Invalid status transition: <from> -> <to>" }` |

More detail: [`docs/api.md`](docs/api.md).

## Setup Instructions

### Prerequisites

- Java 21
- Maven
- Node.js + npm (for frontend)
- DynamoDB Local or AWS DynamoDB
- AWS credentials/config for SNS/SES/Lambda paths as needed

### 1. Configure backend environment

Copy and edit the backend env file:

```bash
cp backend/.env.example backend/.env
```

Relevant properties (`backend/src/main/resources/application.properties`):

| Property | Default / Env | Notes |
| --- | --- | --- |
| `server.port` | `8080` | API port |
| `aws.region` | `${AWS_REGION:ap-southeast-2}` | Used by DynamoDB/SNS clients |
| `aws.access-key-id` | `${AWS_ACCESS_KEY_ID:}` | Optional static credentials |
| `aws.secret-access-key` | `${AWS_SECRET_ACCESS_KEY:}` | Optional static credentials |
| `aws.session-token` | `${AWS_SESSION_TOKEN:}` | Optional session token |
| `aws.dynamodb.table` | `${DYNAMODB_TABLE:Notification}` | DynamoDB table name |
| `aws.dynamodb.endpoint` | `${DYNAMODB_ENDPOINT:}` | Set for DynamoDB Local (e.g. `http://localhost:8000`); empty for real AWS |
| `aws.sns.topic-arn` | `${SNS_TOPIC_ARN:...}` | SNS topic ARN used on create |

### 2. Create DynamoDB table (local example)

```bash
aws dynamodb create-table \
  --endpoint-url http://localhost:8000 \
  --region ap-southeast-2 \
  --table-name Notification \
  --attribute-definitions \
    AttributeName=id,AttributeType=S \
    AttributeName=recipient,AttributeType=S \
    AttributeName=status,AttributeType=S \
  --key-schema AttributeName=id,KeyType=HASH \
  --global-secondary-indexes '[
    {"IndexName":"RecipientIndex","KeySchema":[{"AttributeName":"recipient","KeyType":"HASH"}],"Projection":{"ProjectionType":"ALL"}},
    {"IndexName":"StatusIndex","KeySchema":[{"AttributeName":"status","KeyType":"HASH"}],"Projection":{"ProjectionType":"ALL"}}
  ]' \
  --billing-mode PAY_PER_REQUEST
```

### 3. Run backend

```bash
cd backend
mvn spring-boot:run
```

API: `http://localhost:8080/api/notifications`

### 4. Run frontend

```bash
cd frontend
npm install
npm run dev
```

Vite serves the console (default `http://localhost:5173`) and proxies `/api` to `http://localhost:8080`.

### 5. Build Lambda workers

```bash
cd lambda-workers/email-worker && mvn package
cd ../sms-worker && mvn package
cd ../inapp-worker && mvn package
```

Worker environment variables:
- Common: `AWS_REGION`, `DYNAMODB_TABLE`
- Email worker: `SES_FROM_EMAIL` (required)

## Screenshots of AWS Integrations

No AWS Console screenshots are committed to this repository. For project documentation/demo evidence, capture:

- SNS topic and SQS subscriptions (fanout)
- SQS queues (email/sms/in-app) and Lambda event source mappings
- Lambda function configurations/environment variables
- DynamoDB `Notification` table/items showing status transitions
- CloudWatch logs for a processed message

Suggested location if added later: `docs/screenshots/`.

## What Isn't Implemented / Scope Notes

- **SMS provider integration not completed**: SMS worker validates/claims the message but intentionally marks it `FAILED` ("SMS provider is not configured").
- **No production deployment**: no deployed environment, CI/CD pipeline, or runnable Terraform infrastructure (`infra/terraform/main.tf` is empty).
- **No production authentication or multi-tenancy**: API is unauthenticated; no users/tenants/authorization boundaries.
- **No production-grade retry/recovery implementation**: relies on basic DynamoDB conditional claims and SQS/Lambda retry behavior; no DLQ/redrive configuration in code, no outbox, no deduplication store, no rate limiting, no scheduled recovery worker.
- **SNS routing is not fully defined in code/IaC**: backend publishes message body only (no message attributes/filter policy setup in repo).
- **Email delivery constraints**: SES requires verified identities/configuration; worker keeps uncertain non-4xx SES failures as `PROCESSING` to avoid duplicate sends (manual/operator handling may be needed).
- **Local/dev rough edges**: `GET /api/notifications` performs a DynamoDB scan; CORS is not explicitly configured; frontend "New notification" button label is visual only (behavior unchanged).

## Docs

- [API reference](docs/api.md)
- [Architecture notes](docs/architecture.md)
