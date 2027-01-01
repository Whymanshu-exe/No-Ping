# No-Ping

A notification engine backend built with Spring Boot and Amazon DynamoDB (local). It provides a REST API to create, query, transition, and delete notifications across `EMAIL`, `SMS`, and `IN_APP` channels.

## Project Status

- **Implemented:** `backend/` — Spring Boot REST API with DynamoDB persistence, request validation, status transition enforcement, and Global Secondary Index (GSI) queries.
- **Planned / Scaffolded (currently empty):**
  - `frontend/` — `src/App.jsx`, `src/components/`, `src/pages/`
  - `lambda/` — `email-worker/`, `sms-worker/`, `inapp-worker/`
  - `infra/terraform/main.tf`
  - `docs/api.md`, `docs/architecture.md`

## Tech Stack

- **Java:** 21
- **Framework:** Spring Boot 4.2.1 (`spring-boot-starter-web`, `spring-boot-starter-validation`)
- **Database:** Amazon DynamoDB via AWS SDK v2 (`software.amazon.awssdk:dynamodb:2.31.54`)
- **Build Tool:** Maven

## Project Structure

```text
No-Ping/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/notification/
│       │   ├── NotificationEngineApplication.java
│       │   ├── config/DynamoDBConfig.java
│       │   ├── controllers/NotificationController.java
│       │   ├── dto/
│       │   │   ├── NotificationRequest.java
│       │   │   └── NotificationResponse.java
│       │   ├── enums/NotificationStatus.java
│       │   ├── exception/GlobalExceptionHandler.java
│       │   ├── model/
│       │   │   ├── Notification.java
│       │   │   └── NotificationChannel.java
│       │   ├── repository/NotificationRepository.java
│       │   └── service/NotificationService.java
│       └── resources/application.properties
├── docs/          # Empty placeholders (api.md, architecture.md)
├── frontend/      # Empty placeholder
├── infra/         # Empty placeholder (terraform/main.tf)
└── lambda/        # Empty worker directories (email, sms, inapp)
```

## Getting Started

### Prerequisites

- Java 21
- Maven
- DynamoDB Local running on `http://localhost:8000`
- AWS CLI (optional, for creating the local table)

### 0. Configure Environment

Copy `backend/.env.example` to `backend/.env` and fill in your values. Spring Boot loads `backend/.env` automatically via `spring.config.import=optional:file:.env[.properties]` in `application.properties`. Leave `DYNAMODB_ENDPOINT` empty for real AWS DynamoDB; `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, and optional `AWS_SESSION_TOKEN` from `.env` are used by both the DynamoDB and SNS clients when set, otherwise `DefaultCredentialsProvider` is used.

### 1. Create the DynamoDB Table

The repository expects a table named `Notification` with partition key `id` and two Global Secondary Indexes: `RecipientIndex` and `StatusIndex`.

```bash
aws dynamodb create-table \
  --endpoint-url http://localhost:8000 \
  --region ap-south-1 \
  --table-name Notification \
  --attribute-definitions \
    AttributeName=id,AttributeType=S \
    AttributeName=recipient,AttributeType=S \
    AttributeName=status,AttributeType=S \
  --key-schema AttributeName=id,KeyType=HASH \
  --global-secondary-indexes '[
    {
      "IndexName": "RecipientIndex",
      "KeySchema": [{"AttributeName": "recipient", "KeyType": "HASH"}],
      "Projection": {"ProjectionType": "ALL"}
    },
    {
      "IndexName": "StatusIndex",
      "KeySchema": [{"AttributeName": "status", "KeyType": "HASH"}],
      "Projection": {"ProjectionType": "ALL"}
    }
  ]' \
  --billing-mode PAY_PER_REQUEST
```

### 2. Run the Backend

```bash
cd backend
mvn spring-boot:run
```

The API starts on `http://localhost:8080`.

### Configuration

`backend/src/main/resources/application.properties`:

| Property | Default | Notes |
| --- | --- | --- |
| `spring.application.name` | `notification-engine` | Application name |
| `server.port` | `8080` | HTTP server port |
| `aws.region` | `ap-southeast-2` | From `AWS_REGION`; read by `DynamoDBConfig` and `SNSConfig` |
| `aws.dynamodb.table` | `Notification` | From `DYNAMODB_TABLE`; read by `NotificationRepository` |
| `aws.access-key-id`, `aws.secret-access-key`, `aws.session-token` | *(empty)* | From `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_SESSION_TOKEN`; used by `awsCredentialsProvider()` when set, otherwise `DefaultCredentialsProvider` |
| `aws.dynamodb.endpoint` | *(empty)* | From `DYNAMODB_ENDPOINT`; when set (e.g. `http://localhost:8000`), `DynamoDBConfig` overrides the endpoint and uses static `local` credentials; when empty, targets real AWS DynamoDB |
| `aws.sns.topic-arn` | `arn:aws:sns:ap-southeast-2:984419530314:notification-events` | From `SNS_TOPIC_ARN`; read by `SNSService` |

## API Reference

Base path: `/api/notifications`

| Method | Endpoint | Description | Success Status |
| --- | --- | --- | --- |
| `POST` | `/api/notifications` | Create a new notification (`PENDING`) | `201 Created` |
| `GET` | `/api/notifications` | List all notifications (paginated DynamoDB scan) | `200 OK` |
| `GET` | `/api/notifications/{id}` | Get a notification by UUID | `200 OK` |
| `GET` | `/api/notifications/recipient/{recipient}` | Query notifications by recipient (`RecipientIndex`) | `200 OK` |
| `GET` | `/api/notifications/status/{status}` | Query notifications by status (`StatusIndex`) | `200 OK` |
| `PATCH` | `/api/notifications/{id}/status?status={status}` | Update notification status | `200 OK` |
| `DELETE` | `/api/notifications/{id}` | Delete a notification by UUID | `204 No Content` |

### Request Body (`POST /api/notifications`)

| Field | Type | Validation |
| --- | --- | --- |
| `recipient` | `string` | Required, must not be blank |
| `channel` | `EMAIL` \| `SMS` \| `IN_APP` | Required |
| `subject` | `string` | Optional, max 150 characters |
| `message` | `string` | Required, must not be blank |

### Response Body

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

`NotificationService` enforces the following state machine:

```mermaid
stateDiagram-v2
    PENDING --> PROCESSING
    PROCESSING --> SENT
    PROCESSING --> FAILED
    FAILED --> PROCESSING
```

`SENT` is terminal. Any other transition returns `409 Conflict`.

### Error Responses

| HTTP Status | Trigger | Body Format |
| --- | --- | --- |
| `400 Bad Request` | Request validation failure | `{ "<field>": "<message>" }` |
| `404 Not Found` | Notification ID not found | `{ "error": "Notification not found" }` |
| `409 Conflict` | Invalid status transition | `{ "error": "Invalid status transition: <from> -> <to>" }` |

### Quick `curl` Examples

```bash
# Create a notification
curl -X POST http://localhost:8080/api/notifications \
  -H "Content-Type: application/json" \
  -d '{
    "recipient": "user@example.com",
    "channel": "EMAIL",
    "subject": "Hello",
    "message": "Test notification"
  }'

# Query by recipient
curl http://localhost:8080/api/notifications/recipient/user@example.com

# Query by status
curl http://localhost:8080/api/notifications/status/PENDING

# Transition status
curl -X PATCH "http://localhost:8080/api/notifications/<id>/status?status=PROCESSING"

# Delete a notification
curl -X DELETE http://localhost:8080/api/notifications/<id>
```

## Notes

- `NotificationRequest` validates `message` with `@NotBlank`, though the current validation message text says `"Message cannot exceed 5000 characters"`.
