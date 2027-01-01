# API Documentation

Base URL (local): `http://localhost:8080`
Base path: `/api/notifications`

The frontend dev server proxies `/api` to `http://localhost:8080` (see `frontend/vite.config.js`).

## Endpoints

| Method | Path | Description | Success |
| --- | --- | --- | --- |
| `POST` | `/api/notifications` | Create a notification, save as `PENDING`, publish to SNS | `201 Created` |
| `GET` | `/api/notifications` | List all notifications | `200 OK` |
| `GET` | `/api/notifications/{id}` | Get one notification by UUID | `200 OK` |
| `GET` | `/api/notifications/recipient/{recipient}` | List by exact recipient (DynamoDB GSI query) | `200 OK` |
| `GET` | `/api/notifications/status/{status}` | List by status (DynamoDB GSI query) | `200 OK` |
| `PATCH` | `/api/notifications/{id}/status?status={status}` | Update notification status | `200 OK` |
| `DELETE` | `/api/notifications/{id}` | Delete notification | `204 No Content` |

## Data Types

### Channel

`EMAIL` | `SMS` | `IN_APP`

### Status

`PENDING` | `PROCESSING` | `SENT` | `FAILED`

## Create Notification

`POST /api/notifications`

Request body:

```json
{
  "recipient": "user@example.com",
  "channel": "EMAIL",
  "subject": "Welcome",
  "message": "Thanks for signing up."
}
```

Validation rules (`NotificationRequest`):

| Field | Required | Rules |
| --- | --- | --- |
| `recipient` | yes | `@NotBlank` |
| `channel` | yes | `@NotNull`, valid enum |
| `subject` | no | max 150 chars |
| `message` | yes | `@NotBlank` (message text currently says "Message cannot exceed 5000 characters") |

Response (`201`):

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

Side effect: backend publishes the notification JSON to the configured SNS topic.

## Get / Query

### Get by ID
`GET /api/notifications/{id}`

### Get by recipient
`GET /api/notifications/recipient/{recipient}`

`recipient` is matched exactly as stored.

### Get by status
`GET /api/notifications/status/{status}`

Example:

```bash
curl http://localhost:8080/api/notifications/status/PENDING
```

## Update Status

`PATCH /api/notifications/{id}/status?status={status}`

Example:

```bash
curl -X PATCH "http://localhost:8080/api/notifications/<uuid>/status?status=PROCESSING"
```

Allowed transitions (enforced by `NotificationService`):

| Current | Allowed next |
| --- | --- |
| `PENDING` | `PROCESSING` |
| `PROCESSING` | `SENT`, `FAILED` |
| `FAILED` | `PROCESSING` |
| `SENT` | *(none)* |

## Delete

`DELETE /api/notifications/{id}`

Returns `204 No Content`.

## Error Responses

`GlobalExceptionHandler` returns:

| Status | Condition | Example body |
| --- | --- | --- |
| `400 Bad Request` | Bean validation errors | `{"recipient":"Recipient cannot be empty"}` |
| `404 Not Found` | Missing notification | `{"error":"Notification not found"}` |
| `409 Conflict` | Invalid status transition | `{"error":"Invalid status transition: SENT -> PROCESSING"}` |

## Notes / Limitations

- No authentication or tenant scoping.
- No pagination/filter query params for `GET /api/notifications` (backend scans table).
- No CORS config is explicitly defined in backend.
- Error handling is minimal (validation/not-found/conflict paths are explicitly handled).
