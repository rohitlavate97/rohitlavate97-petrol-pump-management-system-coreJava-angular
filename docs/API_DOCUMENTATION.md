# REST API Documentation

This document defines the conventions every endpoint follows and catalogues all planned
endpoints. Detailed per-endpoint documentation (headers, parameters, request/response
JSON, validation rules, status codes) is added in the phase that implements each module.

## 1. Conventions

### Base URL and versioning

```text
http://localhost:8080/api/v1      (development)
https://<host>/api/v1             (production, behind Nginx)
```

Paths use plural, kebab-case nouns (`/fuel-categories`, `/leave-requests`).
Actions that are not plain CRUD use a sub-resource verb with `POST`
(`/sales/{id}/cancel`, `/leave-requests/{id}/approve`).

### HTTP methods

| Method | Use | Success status |
|--------|-----|----------------|
| `GET` | Read a resource or a page of resources | `200 OK` |
| `POST` | Create a resource or trigger an action | `201 Created` (+ `Location` header) / `200 OK` for actions |
| `PUT` | Replace all editable fields of a resource | `200 OK` |
| `PATCH` | Change one aspect (status, price, assignment) | `200 OK` |
| `DELETE` | Soft delete when safe | `204 No Content` |

### Request headers

| Header | Required | Notes |
|--------|----------|-------|
| `Content-Type: application/json` | For requests with a body | Otherwise `415 Unsupported Media Type` |
| `Accept: application/json` | Optional | Responses are always JSON except exports |
| `Authorization: Bearer <access-token>` | All endpoints except public ones | Public: health, login, register, refresh, forgot/reset password |
| `Idempotency-Key: <uuid>` | `POST /sales` | Retrying with the same key returns the original sale |
| `X-Request-Id` | Optional | Echoed back; generated if absent |

Request bodies are limited to 1 MB (`413 Payload Too Large`).

### Success envelope

```json
{
  "success": true,
  "message": "Fuel category created successfully",
  "data": { "id": 1, "name": "Petrol", "code": "PETROL", "pricePerLitre": 105.50 },
  "timestamp": "2026-11-16T10:00:00+05:30"
}
```

`data` is an object, an array, a page object, or `null`. `204` responses have no body.

### Error envelope

```json
{
  "success": false,
  "message": "Validation failed",
  "error": {
    "code": "VALIDATION_FAILED",
    "status": 422,
    "path": "/api/v1/fuel-categories",
    "requestId": "8f14e45f-ea9e-4b7c-9c3a-1d2f3a4b5c6d",
    "fieldErrors": [
      { "field": "pricePerLitre", "message": "must be greater than 0", "rejectedValue": -5 }
    ]
  },
  "timestamp": "2026-11-16T10:00:00+05:30"
}
```

`fieldErrors` appears only for validation failures. Messages are safe for end users;
internal details and stack traces are never returned.

### Status codes

| Status | When |
|--------|------|
| `200 OK` | Successful read, update or action |
| `201 Created` | Resource created |
| `204 No Content` | Successful delete or logout |
| `400 Bad Request` | Malformed JSON, wrong parameter type, missing required header |
| `401 Unauthorized` | Missing, invalid or expired access token |
| `403 Forbidden` | Authenticated but lacking the required permission |
| `404 Not Found` | Unknown resource id or route |
| `405 Method Not Allowed` | Route exists for another method (`Allow` header lists them) |
| `409 Conflict` | Duplicate unique value, or a business rule conflict (insufficient stock, invalid state transition) |
| `413 Payload Too Large` | Body over 1 MB |
| `415 Unsupported Media Type` | Body sent without JSON content type |
| `422 Unprocessable Entity` | Well-formed JSON that fails validation |
| `429 Too Many Requests` | Rate limit exceeded (`Retry-After` header) |
| `500 Internal Server Error` | Unexpected failure (logged with request id) |

### Error codes

| Code | Status | Meaning |
|------|--------|---------|
| `BAD_REQUEST` | 400 | Malformed request |
| `VALIDATION_FAILED` | 422 | One or more field errors |
| `UNAUTHENTICATED` | 401 | No or invalid credentials |
| `TOKEN_EXPIRED` | 401 | Access token expired — client should refresh |
| `ACCESS_DENIED` | 403 | Missing permission |
| `RESOURCE_NOT_FOUND` | 404 | Entity does not exist (or is soft-deleted) |
| `ROUTE_NOT_FOUND` | 404 | No such endpoint |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method |
| `DUPLICATE_RESOURCE` | 409 | Unique value already exists |
| `INSUFFICIENT_STOCK` | 409 | Tank stock lower than requested quantity |
| `INVALID_STATE_TRANSITION` | 409 | e.g. approving an already rejected leave |
| `PAYMENT_MISMATCH` | 422 | Payments do not add up to the sale total |
| `RESOURCE_IN_USE` | 409 | Delete blocked by dependent records |
| `RATE_LIMITED` | 429 | Too many requests |
| `INTERNAL_ERROR` | 500 | Unexpected error |

### Pagination, sorting and filtering

List endpoints are paginated:

```text
GET /api/v1/sales?page=0&size=20&sort=saleTime,desc&from=2026-11-01&to=2026-11-16&status=COMPLETED
```

| Parameter | Default | Rules |
|-----------|---------|-------|
| `page` | `0` | Zero-based (matches Angular Material's `pageIndex`) |
| `size` | `20` | 1–100 |
| `sort` | resource-specific | `field,asc|desc`; repeatable; fields are whitelisted per resource and mapped to columns, never concatenated into SQL |
| `q` | — | Free-text search where supported (name, code, phone) |
| `from`, `to` | — | Inclusive ISO dates for date-based resources |
| other filters | — | Resource-specific, e.g. `status`, `fuelCategoryId`, `employeeId` |

Paged `data`:

```json
{
  "items": [ ],
  "page": 0,
  "size": 20,
  "totalItems": 134,
  "totalPages": 7,
  "sort": ["saleTime,desc"]
}
```

### Data formats

| Type | Format | Example |
|------|--------|---------|
| Money, quantity | JSON number from `BigDecimal` | `105.50`, `25.000` |
| Date | ISO-8601 date | `"2026-11-16"` |
| Time | ISO-8601 local time | `"06:00:00"` |
| Instant | ISO-8601 with offset | `"2026-11-16T10:00:00+05:30"` |
| Enum | Upper snake case string | `"UPI"`, `"PENDING"` |
| Field names | camelCase | `pricePerLitre` |
