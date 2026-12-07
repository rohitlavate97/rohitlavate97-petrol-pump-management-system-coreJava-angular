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

### Routing rules (Phase 3A)

- Paths are **case-sensitive**: `/api/v1/Fuel-Tanks` is not `/api/v1/fuel-tanks`.
- **One trailing slash is ignored**: `/api/v1/fuel-tanks/` is the same as `/api/v1/fuel-tanks`.
  Empty segments (`//`) never match.
- **Literal segments win over variables**: `GET /fuel-tanks/low-stock` reaches the low-stock
  endpoint, not `GET /fuel-tanks/{id}` with `id = "low-stock"`.
- **Path variables** are percent-decoded (`/suppliers/IOC%20West` → `IOC West`); `+` in a
  path is a literal plus. Numeric ids must be positive integers, otherwise `400`.
- **Query parameters** are percent-decoded as UTF-8 with `+` meaning space; repeated keys are
  kept in order (`sort=name,asc&sort=code,desc`); at most 100 parameters per request.
- **HEAD** is supported for every `GET` endpoint (same status and headers, no body).
- Wrong method on an existing path → `405` with `Allow` listing the supported methods.
- Unknown method (e.g. `TRACE`) → `501 NOT_IMPLEMENTED`.

### Request headers

| Header | Required | Notes |
|--------|----------|-------|
| `Content-Type: application/json` | For requests with a body | Case-insensitive; a `charset` parameter, if present, must be UTF-8. Missing or different → `415 UNSUPPORTED_MEDIA_TYPE` |
| `Accept: application/json` | Optional | Responses are always JSON except exports |
| `Authorization: Bearer <access-token>` | Every endpoint not marked public (enforced since 7D) | Public: health, register, login (later also refresh, forgot/reset password). Missing/invalid → `401 UNAUTHENTICATED`, expired → `401 TOKEN_EXPIRED`, both with `WWW-Authenticate: Bearer` |
| `Idempotency-Key: <uuid>` | `POST /sales` | Retrying with the same key returns the original sale |
| `X-Request-Id` | Optional | 1–64 chars of `A-Z a-z 0-9 . _ -`; echoed back. Missing or malformed → a UUID is generated |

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
| `501 Not Implemented` | HTTP method not supported by the server (e.g. `TRACE`) |
| `500 Internal Server Error` | Unexpected failure (logged with request id) |

### Error codes

| Code | Status | Meaning |
|------|--------|---------|
| `BAD_REQUEST` | 400 | Malformed request |
| `VALIDATION_FAILED` | 422 | One or more field errors |
| `UNAUTHENTICATED` | 401 | No or invalid credentials |
| `INVALID_CREDENTIALS` | 401 | Login failed (same message for every cause) |
| `TOKEN_EXPIRED` | 401 | Access token expired — client should refresh |
| `ACCESS_DENIED` | 403 | Missing permission |
| `RESOURCE_NOT_FOUND` | 404 | Entity does not exist (or is soft-deleted) |
| `ROUTE_NOT_FOUND` | 404 | No such endpoint |
| `METHOD_NOT_ALLOWED` | 405 | Wrong HTTP method |
| `DUPLICATE_RESOURCE` | 409 | Unique value already exists |
| `INSUFFICIENT_STOCK` | 409 | Tank stock lower than requested quantity |
| `CAPACITY_EXCEEDED` | 409 | A quantity into a tank larger than its free space |
| `INVALID_STATE_TRANSITION` | 409 | e.g. approving an already rejected leave |
| `PAYMENT_MISMATCH` | 422 | Payments do not add up to the sale total |
| `RESOURCE_IN_USE` | 409 | Delete blocked by dependent records, or a reference to a missing record (database foreign key) |
| `CONSTRAINT_VIOLATION` | 409 | The write conflicts with current data (database check or exclusion constraint, e.g. stock would go negative) |
| `PAYLOAD_TOO_LARGE` | 413 | Request body over 1 MB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | Body sent without `application/json` (UTF-8) content type |
| `RATE_LIMITED` | 429 | Too many requests |
| `SERVICE_UNAVAILABLE` | 503 | Health check failed, or a transient database problem (deadlock, serialization failure, lost connection) — then with `Retry-After` |
| `NOT_IMPLEMENTED` | 501 | Unsupported HTTP method |
| `CORS_REJECTED` | 403 | CORS preflight from a disallowed origin, method or header |

### Response headers (Phase 3B)

Every response, including errors, carries:

| Header | Value |
|--------|-------|
| `X-Request-Id` | Correlation id (also in the error body as `error.requestId` and in every server log line) |
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'` |
| `Referrer-Policy` | `no-referrer` |
| `Cache-Control` | `no-store` (unless an endpoint sets its own) |

Plus, by status: `Allow` on `405`, `WWW-Authenticate: Bearer` on `401`, `Location` on `201`.

### CORS

- Allowed origins come from `cors.allowed-origins` (default `http://localhost:4200`); matching is exact.
- Preflight (`OPTIONS` + `Access-Control-Request-Method`) → `204` with `Access-Control-Allow-Origin`
  (the request's origin, never `*`), `-Allow-Methods`, `-Allow-Headers`
  (`Authorization, Content-Type, X-Request-Id, Idempotency-Key`), `-Max-Age`, `-Allow-Credentials: true`.
  Disallowed origin, method or header → `403 CORS_REJECTED`.
- Actual requests from allowed origins get `Access-Control-Allow-Origin`, `-Allow-Credentials` and
  `Access-Control-Expose-Headers: X-Request-Id, Location`; other origins get no CORS headers.
- `Vary: Origin` on every response to a request that carried an `Origin`.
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
| `sort` | resource-specific | `field` or `field,asc|desc` (direction case-insensitive, default `asc`); repeatable, up to 3, no duplicates; fields are whitelisted per resource and mapped to columns, never concatenated into SQL |
| `q` | — | Free-text search where supported (name, code, phone) |
| `from`, `to` | — | Inclusive ISO dates for date-based resources |
| other filters | — | Resource-specific, e.g. `status`, `fuelCategoryId`, `employeeId` |

Every invalid paging value is a `400 BAD_REQUEST` naming the parameter, e.g.
`Query parameter 'size' must be between 1 and 100` or
`Cannot sort by 'customer_phone'; sortable fields: [id, saleTime, totalAmount]`.
Results always include a final tie-break on `id`, so pages never overlap or skip items when
sort values are equal.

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

### Request body rules (Phase 4A)

Request bodies are parsed strictly; each problem is a `400 BAD_REQUEST` whose `message` names
the field using a JSON path such as `items[0].quantityLitres`:

| Problem | Example | `message` |
|---------|---------|-----------|
| Empty or blank body | (no body) | `Request body is required` |
| JSON `null` | `null` | `Request body must be a JSON object, not null` |
| Malformed JSON | `{"name": }` | `Malformed JSON` |
| Unknown field (often a typo) | `{"pricePerLiter": 105.5}` | `Unknown field 'pricePerLiter'` |
| Wrong type or format | `{"pricePerLitre": "cheap"}`, `{"invoiceDate": "16/11/2026"}` | `Invalid value for field 'pricePerLitre'` |
| Fraction for an integer field | `{"nozzleId": 1.5}` | `Invalid value for field 'nozzleId'` |
| `null` for a required primitive | `{"nozzleId": null}` | `Invalid value for field 'nozzleId'` |
| Wrong top-level shape / trailing content | `[1,2]`, `{} {}` | `JSON does not have the expected structure` |

Semantic rules (blank names, negative prices, ...) are validation errors: `422 VALIDATION_FAILED`
with `fieldErrors`, described next.

### Validation (Phase 4B)

- All invalid fields are reported in **one** `422` response; each field gets **one** message
  (the first rule it breaks).
- `field` is a JSON path: `name`, `supplier.gstin`, `items[1].quantityLitres`, `items[2]`
  (a `null` list element). Cross-field rules are reported under the field they concern
  (e.g. `endDate: must not be before startDate`).
- `rejectedValue` echoes the received value, except for sensitive fields (passwords, tokens),
  where it is `null`.

Shared field rules used across modules:

| Kind | Rule | Example message |
|------|------|-----------------|
| Code | `^[A-Z0-9_]{2,20}$` | `must be 2-20 characters: uppercase letters, digits or underscores` |
| Price per litre | > 0, ≤ 2 decimals, ≤ 10000 | `must have at most 2 decimal places` |
| Litres | > 0, ≤ 3 decimals, ≤ 1,000,000 | `must be greater than 0` |
| Amount (₹) | > 0, ≤ 2 decimals | `must have at most 2 decimal places` |
| Indian mobile | 10 digits starting 6-9 | `must be a 10-digit Indian mobile number starting with 6-9` |
| GSTIN | 15-character layout + check character | `has an invalid check character` |
| E-mail | `local@domain.tld`, ≤ 254 chars | `must be a valid e-mail address` |
| Text length | Counted in Unicode characters (code points) | `must be between 2 and 50 characters` |

Example (`POST /api/v1/fuel-purchases`):

```json
{
  "success": false,
  "message": "Validation failed",
  "error": {
    "code": "VALIDATION_FAILED",
    "status": 422,
    "path": "/api/v1/fuel-purchases",
    "requestId": "0b6f3c1e-7d2a-4c8e-9f41-2a5d7e9c1b30",
    "fieldErrors": [
      { "field": "supplier.gstin", "message": "has an invalid check character", "rejectedValue": "27AAPFU0939F1ZW" },
      { "field": "supplier.portalPassword", "message": "must be between 12 and 128 characters", "rejectedValue": null },
      { "field": "items[1].quantityLitres", "message": "must have at most 3 decimal places", "rejectedValue": 1.2345 }
    ]
  },
  "timestamp": "2026-11-20T10:00:00+05:30"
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

## 2. Roles and access

| Role | Scope |
|------|-------|
| `SUPER_ADMIN` | Everything, including user/role administration and system settings |
| `ADMIN` | All business modules, user management except super admins |
| `MANAGER` | Day-to-day operations: inventory, purchases, sales, attendance, leave approvals, complaints, expenses, reports |
| `EMPLOYEE` | Record sales and meter readings (and see the nozzles), own attendance, own leave, own profile |
| `CUSTOMER` | Own profile, feedback, complaints |

Authorization is permission-based (`FUEL_CATEGORY_WRITE`, `SALE_CANCEL`, ...); roles are
bundles of permissions (Phase 8). The "Access" column below lists the roles that hold the
required permission by default. **Own** means the user can only act on their own records.

## 3. Endpoint catalogue

All paths are relative to `/api/v1`. Abbreviations: SA = SUPER_ADMIN, A = ADMIN,
M = MANAGER, E = EMPLOYEE, C = CUSTOMER.

### System — Phase 2 ✅ implemented

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/health` | Liveness, version and component health | Public |

`GET /api/v1/health` → `200 OK`

```json
{
  "success": true,
  "message": "Service is healthy",
  "data": {
    "status": "UP",
    "application": "Petrol Pump Management System",
    "version": "0.1.0",
    "environment": "DEV",
    "uptimeSeconds": 12,
    "components": [
      { "name": "database", "status": "UP", "detail": "Connection valid" },
      { "name": "diskSpace", "status": "UP", "detail": "10208 MB free" }
    ]
  },
  "timestamp": "2026-11-18T10:00:00+05:30"
}
```

`components` lists every health indicator (database since Phase 6A, disk space since 5A);
`detail` is omitted when an indicator gives none. If any component is DOWN the endpoint answers
`503 SERVICE_UNAVAILABLE` with the failing component names in `message`, so load balancers and
Docker health checks take the instance out of rotation. Any other method → `405` with
`Allow: GET, HEAD`.

### Authentication — Phases 7B–7E

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| POST | `/auth/register` ✅ | Customer self-registration (7B) | Public |
| POST | `/auth/login` ✅ | Access token (7C) + refresh cookie (7E) | Public |
| POST | `/auth/refresh` ✅ | Rotate refresh cookie, new access token (7E) | Public (cookie) |
| POST | `/auth/logout` ✅ | End the session, clear the cookie (7E) | Public (cookie) |
| GET | `/auth/me` ✅ | Current user's profile (7D; permissions added in 8) | Any authenticated |
| POST | `/auth/password/change` ✅ | Change own password; ends all sessions (7F) | Any authenticated |
| POST | `/auth/password/forgot` ✅ | Start reset; always returns 200 (7F) | Public |
| POST | `/auth/password/reset` ✅ | Complete reset with one-time token (7F) | Public |

#### `POST /api/v1/auth/register` (Phase 7B)

Creates a `CUSTOMER` account. Public. `Content-Type: application/json`.

```json
{
  "username": "Asha.K",
  "email": "asha@example.in",
  "password": "tanker arrives every tuesday",
  "fullName": "Asha Kulkarni",
  "phone": "9876543210"
}
```

| Field | Rules |
|-------|-------|
| `username` | Required; 3–50 of letters, digits, `.`, `_`, `-`, starting with a letter; stored lower-case; unique ignoring case |
| `email` | Required; valid address, ≤ 254 characters; stored lower-case; unique ignoring case |
| `password` | Required; 12–128 characters; not a common password; must not contain the username or the e-mail's local part. Never echoed in errors |
| `fullName` | Required; 2–100 characters |
| `phone` | Optional; 10-digit Indian mobile starting with 6–9 |

`201 Created`, `Location: /api/v1/users/1`:

```json
{
  "success": true,
  "message": "Registration successful",
  "data": {
    "id": 1,
    "username": "asha.k",
    "email": "asha@example.in",
    "fullName": "Asha Kulkarni",
    "phone": "9876543210",
    "status": "ACTIVE",
    "roles": ["CUSTOMER"],
    "createdAt": "2026-11-23T04:30:00Z"
  },
  "timestamp": "2026-11-23T10:00:00+05:30"
}
```

Errors: `400` malformed JSON or unknown field, `415` wrong content type, `422 VALIDATION_FAILED`
with every invalid field (the password's `rejectedValue` is always `null`), `409 DUPLICATE_RESOURCE`
(`User with username 'asha.k' already exists` / `... email ...`) — also when two registrations race.
Registration writes a `USER_REGISTERED` audit row with the request id.

#### `POST /api/v1/auth/login` (Phase 7C)

Public. `identifier` is the username or the e-mail address (contains `@`), in any case.

```json
{ "identifier": "asha.k", "password": "tanker arrives every tuesday" }
```

`200 OK` (`Cache-Control: no-store`):

```json
{
  "success": true,
  "message": "Login successful",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9.eyJqdGkiOi...",
    "tokenType": "Bearer",
    "expiresIn": 900,
    "expiresAt": "2026-11-24T04:45:00Z",
    "user": { "id": 1, "username": "asha.k", "email": "asha@example.in", "fullName": "Asha Kulkarni",
              "phone": null, "status": "ACTIVE", "roles": ["CUSTOMER"], "createdAt": "2026-11-23T04:30:00Z" }
  },
  "timestamp": "2026-11-24T10:00:00+05:30"
}
```

The access token is a JWT (HS256) with `sub` (user id), `username`, `roles`, `iss`, `aud`, `jti`,
`iat`, `exp`. It is readable by anyone — it contains no secrets. Send it as
`Authorization: Bearer <accessToken>` (enforced from Phase 7D).

Errors: `422` for a blank identifier or password; **`401 INVALID_CREDENTIALS`
("Invalid username or password") for every failed login** — unknown user, wrong password,
temporarily locked or disabled account — so responses don't reveal which accounts exist.
After 5 wrong passwords (`security.login.max-failed-attempts`) the account is locked for
15 minutes (`security.login.lockout-minutes`). Every attempt is audited (`LOGIN_SUCCEEDED` /
`LOGIN_FAILED` with the reason).

#### Authentication (Phase 7D)

Every endpoint requires `Authorization: Bearer <accessToken>` unless it is explicitly public
(health, register, login). The scheme is case-insensitive. CORS preflight requests never need a
token.

| Situation | Response |
|-----------|----------|
| No `Authorization` header, wrong scheme (`Basic ...`), malformed or forged token | `401 UNAUTHENTICATED`, `WWW-Authenticate: Bearer` |
| Token expired | `401 TOKEN_EXPIRED`, `WWW-Authenticate: Bearer` — refresh and retry (7E) |
| Unknown path | `404` (routing runs before authentication) |
| Authenticated, but the route requires a permission the user's roles don't grant | `403 ACCESS_DENIED` (since 8A) |

Permissions per role (Phase 8A; modules add more):

| Permission | SUPER_ADMIN | ADMIN | MANAGER | EMPLOYEE | CUSTOMER |
|------------|:-:|:-:|:-:|:-:|:-:|
| `USER_READ` | ✓ | ✓ | ✓ | | |
| `USER_MANAGE` | ✓ | ✓ | | | |
| `PRIVILEGED_ROLE_ASSIGN` | ✓ | | | | |
| `AUDIT_READ` | ✓ | ✓ | | | |

A role change takes effect with the user's next access token (at most 15 minutes).

#### `GET /api/v1/auth/me` (Phase 7D; permissions since 8A)

Authenticated. Returns the caller's current profile and permissions, read fresh from the database
(`Cache-Control: no-store`):

```json
{ "user": { "id": 1, "username": "asha.k", "...": "...", "roles": ["MANAGER"] },
  "permissions": ["USER_READ"] }
```

Use `permissions` to show or hide actions in the UI; the server checks every request regardless. A token that is still valid stops working here as soon as the
account is disabled, locked by an administrator or deleted (`401 UNAUTHENTICATED`).

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/v1/auth/me
```

#### Sessions: refresh cookie, `POST /auth/refresh`, `POST /auth/logout` (Phase 7E)

Login also sets the refresh token as a cookie — it never appears in a response body:

```
Set-Cookie: ppms_refresh=<43 chars>; Path=/api/v1/auth; Max-Age=604800; HttpOnly; Secure; SameSite=Strict
```

| Endpoint | Request | Response |
|----------|---------|----------|
| `POST /api/v1/auth/refresh` | Cookie only (no body, no `Authorization`) | `200` with the same body as login and a **new** cookie (the old one is now invalid); `401 UNAUTHENTICATED` if the cookie is missing, unknown, expired, revoked or the account is no longer active |
| `POST /api/v1/auth/logout` | Cookie only | Always `204`; revokes the session if there is one and clears the cookie (`Max-Age=0`) |

Client contract:
- Keep the access token in memory; on `401 TOKEN_EXPIRED` call `/auth/refresh` once, then retry.
- Browsers send the cookie automatically to `/api/v1/auth/*` (with `credentials: 'include'` /
  `withCredentials: true` for cross-origin calls; CORS already allows credentials for configured origins).
- Refresh tokens are **single use**. Presenting an old one again — e.g. a stolen copy — ends the
  whole session for everyone holding it (`REFRESH_TOKEN_REUSE` audit). Serialize refreshes: two
  simultaneous refreshes with the same cookie also end the session.
- Sessions last 7 days without activity (`security.refresh-token-ttl-days`); each refresh restarts the 7 days.

#### Passwords (Phase 7F)

| Endpoint | Body | Success | Errors |
|----------|------|---------|--------|
| `POST /api/v1/auth/password/change` (Bearer) | `{"currentPassword": "...", "newPassword": "..."}` | `204`, refresh cookie cleared | `401` no/invalid token; `422` with `fieldErrors` on `currentPassword` ("is incorrect") or `newPassword` (policy, or "must differ from the current password") |
| `POST /api/v1/auth/password/forgot` | `{"email": "..."}` | **Always** `200` with "If an account exists for this e-mail address, a reset link has been sent" | `422` only for a malformed e-mail |
| `POST /api/v1/auth/password/reset` | `{"token": "...", "newPassword": "..."}` | `204`, refresh cookie cleared | `400 INVALID_RESET_TOKEN` (unknown, used, expired); `422` policy violation — the link stays valid |

- A successful change or reset **ends every session of the user on every device**; log in again.
- Reset links (`security.password-reset.url?token=...`) are valid for 30 minutes and once; a newer
  request invalidates older links. A reset also lifts a temporary login lock-out.
- Links are delivered by the configured notifier: `disabled` (default — nothing is sent until an
  e-mail service exists) or `log` (development only — the link appears in the application log;
  refused in production).
- Every step is audited (`PASSWORD_CHANGED`, `PASSWORD_CHANGE_FAILED`, `PASSWORD_RESET_REQUESTED`,
  `PASSWORD_RESET`); requests for unknown e-mails are not recorded.

### Users and roles — Phase 8

| Method | Path | Description | Permission (roles) |
|--------|------|-------------|--------|
| GET | `/users` ✅ | List users: `role`, `status`, `q` filters, paging, sorting (8B) | `USER_READ` (SA, A, M) |
| GET | `/users/{id}` ✅ | User details (8B) | `USER_READ` (SA, A, M) |
| PUT | `/users/{id}/roles` ✅ | Replace role assignments (8B) | `USER_MANAGE` (SA, A); ADMIN/SUPER_ADMIN accounts: SA only |
| PATCH | `/users/{id}/status` ✅ | Activate, lock, disable (8B) | `USER_MANAGE` (SA, A); ADMIN/SUPER_ADMIN accounts: SA only |
| POST | `/users` | Create staff user — **moved to Phase 14** (employee onboarding creates the staff account) | — |
| GET | `/roles`, `/permissions` | Role and permission listings — **deferred** to the admin screens that need them (Phase 23) | — |

#### User administration (Phase 8B)

`GET /api/v1/users?role=EMPLOYEE&status=ACTIVE&q=sharma&page=0&size=20&sort=username,asc`
- `role` / `status`: enum names, case-insensitive; unknown values → `400` naming the allowed values.
- `q`: case-insensitive substring of username, e-mail or full name (≤ 100 characters; `%` and `_` match literally).
- `sort`: `username`, `email`, `fullName`, `createdAt`. Response: the standard page envelope (`items`, `page`, `size`, `totalItems`, `totalPages`, `sort`).

`PUT /api/v1/users/{id}/roles` — `{"roles": ["EMPLOYEE", "MANAGER"]}`: the complete new set (1–5 known,
distinct role names), so repeating the call changes nothing. `200` with the updated user.

`PATCH /api/v1/users/{id}/status` — `{"status": "LOCKED"}` (`ACTIVE`, `LOCKED`, `DISABLED`). `200` with the updated user.

Rules (both endpoints):

| Situation | Response |
|-----------|----------|
| Changing your own roles or status | `409 SELF_MODIFICATION` |
| Target is or would become ADMIN/SUPER_ADMIN and you lack `PRIVILEGED_ROLE_ASSIGN` | `403 ACCESS_DENIED` |
| Demoting, locking or disabling the last active SUPER_ADMIN | `409 LAST_SUPER_ADMIN` (race-safe) |
| A role removed, or the account locked/disabled | The user's sessions are revoked at once |
| Re-activating | Also lifts a temporary login lock-out |
| Unknown or deleted user | `404 RESOURCE_NOT_FOUND` |

Every change is audited (`USER_ROLES_CHANGED`, `USER_STATUS_CHANGED`) with before/after values.

#### First SUPER_ADMIN (Phase 8B)

Set all four of `PPMS_BOOTSTRAP_ADMIN_USERNAME`, `_EMAIL`, `_PASSWORD`, `_FULL_NAME` and start the
application: if no active SUPER_ADMIN exists, one is created (password policy applies; an existing
username/e-mail stops startup instead of being promoted). Remove the settings afterwards — they are
ignored while an active SUPER_ADMIN exists. If every SUPER_ADMIN is locked or disabled, the same
settings create a new one (break-glass recovery).

### Fuel categories — Phase 9

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/fuel-categories` ✅ | List (filter `active=true|false`, `q`), paged, sortable (`code`, `name`, `pricePerLitre`, `createdAt`) | `FUEL_READ` (SA, A, M, E) |
| POST | `/fuel-categories` ✅ | Create; the initial price is the first history entry | `FUEL_MANAGE` (SA, A) |
| GET | `/fuel-categories/{id}` ✅ | Details | `FUEL_READ` |
| PUT | `/fuel-categories/{id}` ✅ | Update code, name, description | `FUEL_MANAGE` |
| PATCH | `/fuel-categories/{id}/status` ✅ | `{"active": false}` | `FUEL_MANAGE` |
| PATCH | `/fuel-categories/{id}/price` ✅ | `{"pricePerLitre": 106.20, "reason": "OMC revision"}`; writes price history | `FUEL_MANAGE` |
| GET | `/fuel-categories/{id}/price-history` ✅ | Price changes, newest first, paged | `FUEL_PRICE_HISTORY_READ` (SA, A, M) |
| DELETE | `/fuel-categories/{id}` ✅ | Soft delete; `409 RESOURCE_IN_USE` once tanks/sales reference it (checks added in 10A/13A) | `FUEL_MANAGE` |

Fuel category rules (Phase 9): `code` is 2–20 upper-case letters, digits or `_` (e.g. `PETROL`,
`XP95`), unique; `name` 2–60 characters, unique ignoring case; `pricePerLitre` positive, at most
two decimals, ≤ 10000, returned with two decimals (`105.50`). Re-pricing to the same value
(`106.2` vs `106.20`) is `422`. Duplicates are `409 DUPLICATE_RESOURCE`. Every change is audited;
price changes also record who, when, old → new and the reason in the price history.

### Fuel tanks and stock — Phases 10A–10C

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/fuel-tanks` ✅ | List with current stock, fill %, low-stock flag; filters `status`, `fuelCategoryId`, `q` | `TANK_READ` (SA, A, M) |
| POST | `/fuel-tanks` ✅ | Create with opening stock (recorded as the first ledger movement) | `TANK_MANAGE` (SA, A) |
| GET | `/fuel-tanks/{id}` ✅ | Details | `TANK_READ` |
| PUT | `/fuel-tanks/{id}` ✅ | Update number, fuel (only while empty), capacity, threshold | `TANK_MANAGE` |
| PATCH | `/fuel-tanks/{id}/status` ✅ | `ACTIVE`, `MAINTENANCE`, `INACTIVE` (added in 10A) | `TANK_MANAGE` |
| DELETE | `/fuel-tanks/{id}` ✅ | Soft delete if empty and unused | `TANK_MANAGE` |
| GET | `/fuel-tanks/{id}/calibration` ✅ | Read the chart (10B) | `TANK_READ` (SA, A, M) |
| PUT | `/fuel-tanks/{id}/calibration` ✅ | Replace the whole chart (10B) | `TANK_CALIBRATE` (SA, A, M) |
| GET | `/fuel-tanks/{id}/calibration/volume?dipMm=` ✅ | Convert a dip reading to litres (10B) | `TANK_READ` |
| POST | `/fuel-tanks/{id}/stock-adjustments` ✅ | Book a gain or loss found by dipping, with a reason (10C) | `STOCK_ADJUST` (SA, A, M) |
| GET | `/fuel-tanks/{id}/stock-movements` ✅ | Ledger, paged, newest first; `from`, `to`, `type` (10C) | `TANK_READ` (SA, A, M) |
| GET | `/fuel-tanks/{id}/stock-movements/{movementId}` ✅ | One ledger row of that tank (10C) | `TANK_READ` |
| GET | `/fuel-tanks/low-stock` ✅ | Active tanks below their threshold, most urgent first; `limit` (10C) | `TANK_READ` |

Stock movements (Phase 10C). An adjustment takes
`{"direction": "LOSS", "quantityLitres": 12.5, "reason": "Evaporation loss at morning dip"}` —
`direction` `GAIN` or `LOSS` (exact case), a positive quantity with up to three decimals, and a
reason of 3–255 characters after trimming (stored trimmed). It answers `201` with
`{"movement": {...}, "tank": {...}}` — the signed ledger row (`"quantityLitres": -12.500`,
`"balanceAfterLitres": 4987.500`) and the tank afterwards — and `Location:
/api/v1/fuel-tanks/1/stock-movements/{movementId}`. The tank row is locked for the whole
read-check-write, so concurrent adjustments queue instead of overwriting each other. Conflicts with
the locked stock are 409: `INSUFFICIENT_STOCK` (a loss larger than the stock), `CAPACITY_EXCEEDED`
(a gain larger than the free space), `TANK_INACTIVE` (tanks under `MAINTENANCE` can be adjusted).
Every adjustment is audited (`STOCK_ADJUSTED`, with the balance before and after).

`GET /fuel-tanks/1/stock-movements?from=2026-11-01&to=2026-11-30&type=ADJUSTMENT_LOSS&page=0&size=20`
— `from` and `to` are calendar days in the business time zone (`app.time-zone`, default
`Asia/Kolkata`), both inclusive, either optional; `from` after `to`, a malformed date or an
unknown `type` (`OPENING`, `ADJUSTMENT_GAIN`, `ADJUSTMENT_LOSS`) is 400. Default order is newest
first (`createdAt,desc` then `id,desc`); `sort=createdAt,asc` reverses it. Each row:
`id, tankId, type, quantityLitres (signed), balanceAfterLitres, reason, createdBy, createdAt`.

`GET /fuel-tanks/low-stock?limit=5` (`limit` 1–100, default 20) lists `ACTIVE` tanks whose stock
is strictly below their threshold, most urgent first: the lowest share of its own threshold
(`percentOfThreshold`), then fewer litres, then tank number. Each entry carries
`shortfallLitres` (threshold − stock, the least to order) and `refillableLitres` (capacity −
stock, the most the tank can take). The literal path is matched before `/fuel-tanks/{id}`.

Calibration (Phase 10B): `PUT` takes `{"points": [{"dipMm": 0, "volumeLitres": 0}, ...]}` —
the complete chart, 2–2000 points in any order (returned sorted). Dips have at most one decimal,
volumes three; no duplicate dips; volumes strictly increase with the dip; the largest volume may
not exceed the tank's capacity. Point errors name the point (`points[3].dipMm`); chart-level
errors are reported on `points`. A replace is atomic and serialized per tank. `volume?dipMm=1500.5`
answers `{"dipMm": 1500.5, "volumeLitres": 14505.500, "interpolated": true}` — linear
interpolation between the surrounding rows, rounded to millilitres; a dip outside the chart is
422 on `dipMm`; a tank without a chart is 409 `CALIBRATION_MISSING`.

Fuel tank rules (Phase 10A): `tankNumber` 1–20 upper-case letters, digits, `_` or `-`, unique;
quantities in litres with up to three decimals; `0 ≤ minThresholdLitres < capacityLitres`;
`openingStockLitres` (default 0) `≤ capacityLitres`. A missing or inactive `fuelCategoryId` is a
422 on that field. Conflicts with the current stock are 409: `CAPACITY_BELOW_STOCK`,
`TANK_NOT_EMPTY` (change of fuel or delete while fuel remains). Deleting a fuel category held by a
tank is 409 `RESOURCE_IN_USE`. Responses include `fuelCategoryCode`, `fuelCategoryName`,
`fillPercent` (one decimal) and `lowStock` (stock strictly below the threshold).

### Dispensers, nozzles, meter readings and maintenance — Phases 11A–11D

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/dispensers` ✅ | List; filters `status`, `q` (code or name); sort `code` (default), `name`, `installedOn`, `createdAt` | `DISPENSER_READ` (SA, A, M) |
| POST | `/dispensers` ✅ | Create (11A) | `DISPENSER_MANAGE` (SA, A) |
| GET | `/dispensers/{id}` ✅ | Details | `DISPENSER_READ` |
| PUT | `/dispensers/{id}` ✅ | Replace details (not the status) | `DISPENSER_MANAGE` |
| PATCH | `/dispensers/{id}/status` ✅ | `ACTIVE` / `MAINTENANCE` / `INACTIVE` | `DISPENSER_STATUS` (SA, A, M) |
| DELETE | `/dispensers/{id}` ✅ | Soft delete; 409 `RESOURCE_IN_USE` while nozzles are fitted | `DISPENSER_MANAGE` |
| GET | `/dispensers/{id}/nozzles` ✅ | A dispenser's nozzles by number (11B) | `DISPENSER_READ` |
| POST | `/dispensers/{id}/nozzles` ✅ | Fit a nozzle drawing from a tank (11B) | `DISPENSER_MANAGE` (SA, A) |
| GET | `/nozzles` ✅ | Search; filters `dispenserId`, `tankId`, `status`; sort `dispenserId`, `nozzleNumber` (default), `createdAt` (11B) | `DISPENSER_READ` |
| GET | `/nozzles/{id}` ✅ | Details (11B) | `DISPENSER_READ` |
| PUT | `/nozzles/{id}` ✅ | Renumber / connect to another tank (11B) | `DISPENSER_MANAGE` |
| PATCH | `/nozzles/{id}/status` ✅ | `ACTIVE` / `MAINTENANCE` / `INACTIVE` (11B) | `DISPENSER_STATUS` (SA, A, M) |
| DELETE | `/nozzles/{id}` ✅ | Soft delete; frees the number (11B) | `DISPENSER_MANAGE` |
| GET | `/shifts` ✅ | Shift definitions (Morning, Evening, Night) (11C) | `METER_READING_READ` (SA, A, M, E) |
| POST | `/nozzles/{id}/meter-readings` ✅ | Open the shift's reading (11C) | `METER_READING_RECORD` (SA, A, M, E) |
| GET | `/nozzles/{id}/meter-readings` ✅ | A nozzle's readings; `from`, `to` (11C) | `METER_READING_READ` |
| GET | `/meter-readings` ✅ | Search; `nozzleId`, `shiftId`, `from`, `to`, `status` (`OPEN`/`CLOSED`) (11C) | `METER_READING_READ` |
| GET | `/meter-readings/{id}` ✅ | One reading (11C) | `METER_READING_READ` |
| POST | `/meter-readings/{id}/close` ✅ | Close with the closing reading (11C) | `METER_READING_RECORD` |
| PATCH | `/meter-readings/{id}` ✅ | Correct the nozzle's latest reading, with a reason (11C) | `METER_READING_REVIEW` (SA, A, M) |
| GET | `/meter-readings/discrepancies` ✅ | Readings with an opening gap; `from`, `to`; recorded-sales mismatches join in 13A (11C) | `METER_READING_REVIEW` |
| POST | `/nozzles/{id}/maintenance` ✅ | Start nozzle maintenance; moves nozzle to `MAINTENANCE` (11D) | `DISPENSER_STATUS` (SA, A, M) |
| GET | `/nozzles/{id}/maintenance` ✅ | A nozzle's maintenance logs; `from`, `to`, `type`, `status` (11D) | `DISPENSER_READ` (SA, A, M, E) |
| GET | `/nozzles/{id}/maintenance/summary` ✅ | Completed duration and cost totals for one nozzle; `from`, `to` (11D) | `DISPENSER_READ` |
| GET | `/nozzle-maintenance` ✅ | Search across nozzles; `nozzleId`, `dispenserId`, `from`, `to`, `type`, `status` (11D) | `DISPENSER_READ` |
| GET | `/nozzle-maintenance/summary` ✅ | Duration and cost totals per nozzle; `dispenserId`, `from`, `to` (11D) | `DISPENSER_READ` |
| GET | `/nozzle-maintenance/{id}` ✅ | One maintenance log (11D) | `DISPENSER_READ` |
| POST | `/nozzle-maintenance/{id}/complete` ✅ | Complete maintenance with cost and optional return to `ACTIVE` (11D) | `DISPENSER_STATUS` (SA, A, M) |
| POST | `/nozzle-maintenance/{id}/cancel` ✅ | Cancel an open maintenance log with a reason (11D) | `DISPENSER_STATUS` (SA, A, M) |

Dispensers (Phase 11A). `POST` takes
`{"code": "D1", "name": "Front island", "make": "Tokheim", "serialNumber": "TK-100", "installedOn": "2024-05-01"}`.
`code` is 1–20 upper-case letters, digits, `_` or `-`; `name` up to 100 characters; `make`
(≤ 100), `serialNumber` (1–60 letters, digits, `/ . _ -`, stored upper-case) and `installedOn`
(ISO date, from 1950 up to today in the business time zone) are optional. `PUT` has the same
body and replaces every detail — an omitted optional field is cleared. Code and serial number are
unique among live dispensers ignoring case (409 `DUPLICATE_RESOURCE` naming the field); a deleted
dispenser frees both. Responses add `status` and `canDispense` (only `ACTIVE` dispenses; an
`INACTIVE` dispenser also takes no new nozzles). Setting the current status again is a no-op.
Every change is audited (`DISPENSER_CREATED`, `_UPDATED`, `_STATUS_CHANGED`, `_DELETED`).

Nozzles (Phase 11B). Fitting takes `{"nozzleNumber": 2, "tankId": 1, "openingMeterReading": 125430.5}`
— a number 1–99 unique on the dispenser among live nozzles, the tank it draws from, and the
totalizer reading when fitted (optional, default 0; ≥ 0, up to three decimals). `PUT` takes
`{"nozzleNumber": 3, "tankId": 2}`. Responses: `id, label` (e.g. `D1-N2`), `dispenserId,
dispenserCode, nozzleNumber, tankId, tankNumber, fuelCategoryId, fuelCategoryCode,
fuelCategoryName` (the tank's fuel — a nozzle has none of its own), `openingMeterReading,
currentMeterReading` (moved on by meter readings in 11C), `status`, `canDispense` (nozzle,
dispenser and tank all `ACTIVE`), `createdAt, updatedAt`.

Meter readings (Phase 11C). At the start of a shift the attendant opens a reading per nozzle —
`POST /nozzles/1/meter-readings` with `{"shiftId": 1, "readingDate": "2026-12-04", "openingReading": 125430.5}`
(`readingDate` optional: the business day whose shift is running now, so 01:30 on the 5th
belongs to the 4th's night shift) — and closes it at the end with
`POST /meter-readings/{id}/close` `{"closingReading": 125880.625}`. Responses: `id, nozzleId,
nozzleLabel, shiftId, shiftName, readingDate, status, previousReading` (where the nozzle's meter
stood), `openingReading, closingReading, openingGapLitres` (opening − previous: fuel through the
meter that nobody recorded), `dispensedLitres` (closing − opening, `null` while open), `openedBy,
openedAt, closedBy, closedAt`. Opening and closing move the nozzle's `currentMeterReading`.
Conflicts (409): `SHIFT_NOT_STARTED` (before the shift's start minus its grace minutes),
`NOZZLE_NOT_IN_SERVICE` (the nozzle, dispenser or tank can't dispense), `READING_ALREADY_OPEN`,
`DUPLICATE_RESOURCE` (the nozzle already has a reading for that day and shift), `METER_BEHIND`
(below the meter's last reading), `READING_CLOSED`, `CLOSING_BELOW_OPENING`; an unknown shift is
422 on `shiftId`. A manager corrects mistyped values with `PATCH /meter-readings/{id}`
`{"closingReading": 1450, "reason": "Digits swapped"}` (at least one value; reason 3–255
characters) — only the nozzle's latest reading (`READING_NOT_LATEST`), no closing value while open
(`READING_NOT_CLOSED`); the meter follows, also backwards. While a reading is open, the nozzle
can't be removed or moved to another tank (409 `READING_OPEN`). Audited: `METER_READING_OPENED`,
`_CLOSED`, `_CORRECTED` (before, after, reason).

Nozzle maintenance (Phase 11D). Starting work (`POST /nozzles/{id}/maintenance`) takes
`{"maintenanceType": "REPAIR", "description": "Replace swivel seal", "startedAt": "...", "performedBy": "Ramesh"}`
(`maintenanceType` ∈ `CALIBRATION`, `CLEANING`, `INSPECTION`, `PREVENTIVE`, `REPAIR`,
`REPLACEMENT`; `startedAt` optional, default now, not in the future; `performedBy` optional,
≤ 100 chars). Starting moves the nozzle to `MAINTENANCE` (refused with 409 `READING_OPEN` if a
shift reading is open, or 409 `MAINTENANCE_ALREADY_OPEN` if another log is `IN_PROGRESS`). While a
log is `IN_PROGRESS`, `DELETE /nozzles/{id}` and `PATCH /nozzles/{id}/status` return 409
`MAINTENANCE_OPEN` (re-plumbing via `PUT /nozzles/{id}` stays allowed). Completing
(`POST /nozzle-maintenance/{id}/complete`) accepts
`{"cost": 850.50, "completedAt": "...", "performedBy": "...", "notes": "...", "returnToService": true}`
(`cost` optional, default `0.00`, ≥ 0 with up to 2 decimals; `completedAt` optional, default now,
not before `startedAt` -> 409 `INVALID_COMPLETION_TIME`; `returnToService` optional, default
`true`, returns the nozzle to `ACTIVE` or leaves it in `MAINTENANCE` when `false`). Cancelling
(`POST /nozzle-maintenance/{id}/cancel`) requires `{"reason": "...", "returnToService": true}` and
excludes the aborted log from duration/cost totals. Responses include `duration` (ISO-8601
`Duration`) and `durationMinutes`; summaries return `completedCount`, `inProgressCount`,
`cancelledCount`, `totalDuration`, `totalDurationMinutes` and `totalCost`. Date filters `from`/`to`
are inclusive calendar days in the station's business time zone (`startedAt`). Audited:
`NOZZLE_MAINTENANCE_STARTED`, `_COMPLETED`, `_CANCELLED`.

Errors: unknown dispenser 404; unknown tank 422 on `tankId`; 409 `DISPENSER_INACTIVE` (fitting to
an inactive dispenser — one under maintenance is fine), `TANK_INACTIVE` (drawing from an
inactive tank), `NOZZLE_ACTIVE` (connecting an `ACTIVE` nozzle to another tank — set it to
`MAINTENANCE` or `INACTIVE` first), `DUPLICATE_RESOURCE` (number taken, naming the label). While a
live nozzle draws from a tank, the tank can't be deleted or change its fuel, and a dispenser
with live nozzles can't be deleted (409 `RESOURCE_IN_USE`). Audited: `NOZZLE_CREATED`, `_UPDATED`,
`_STATUS_CHANGED`, `_DELETED`.

### Suppliers and purchases — Phases 12A–12B

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET / POST | `/suppliers` ✅ | List (`status`, `q`) / register supplier (12A) | `SUPPLIER_READ` / `SUPPLIER_MANAGE` (SA, A, M) |
| GET / PUT / DELETE | `/suppliers/{id}` ✅ | Details / update / soft delete (409 `RESOURCE_IN_USE` while open POs exist) (12A) | `SUPPLIER_READ` / `SUPPLIER_MANAGE` |
| PATCH | `/suppliers/{id}/status` ✅ | `ACTIVE` / `INACTIVE` (12A) | `SUPPLIER_MANAGE` |
| GET / POST | `/purchase-orders` ✅ | Search (`supplierId`, `status`, `from`, `to`, `q`) / create draft or submitted PO (12A) | `PURCHASE_READ` / `PURCHASE_ORDER_MANAGE` (SA, A, M) |
| GET / PUT | `/purchase-orders/{id}` ✅ | Details with items / edit `DRAFT` PO (12A) | `PURCHASE_READ` / `PURCHASE_ORDER_MANAGE` |
| PATCH | `/purchase-orders/{id}/status` ✅ | Transition `DRAFT → SUBMITTED/CANCELLED`, `SUBMITTED → CANCELLED` (with `reason`) (12A) | `PURCHASE_ORDER_MANAGE` |
| GET / POST | `/fuel-purchases` ✅ | Search (`supplierId`, `purchaseOrderId`, `fuelCategoryId`, `tankId`, `paymentStatus`, `from`, `to`, `q`) / receive delivery into tank (12B) | `PURCHASE_READ` / `PURCHASE_RECEIVE` (SA, A, M) |
| GET | `/fuel-purchases/{id}` ✅ | Invoice and receipt details (12B) | `PURCHASE_READ` (SA, A, M) |
| PATCH | `/fuel-purchases/{id}/payment-status` ✅ | Update supplier payment status and paid amount (12B) | `PURCHASE_PAYMENT_MANAGE` (SA, A) |

Suppliers (Phase 12A). `POST /suppliers` takes
`{"code": "IOCL", "name": "Indian Oil Corp", "gstin": "27AAPFU0939F1ZV", "contactPerson": "Amit", "phone": "9876543210", "email": "depot@iocl.in", "address": "Mumbai"}`.
`code` (2–20 upper-case letters, digits, `_`, `-`) and optional `gstin` (validated with Luhn
mod-36 check character) are unique among live suppliers (`409 DUPLICATE_RESOURCE`). `phone` uses
Indian 10-digit mobile rules (`[6-9]\d{9}`); `email` is lower-cased. `DELETE /suppliers/{id}` is
refused (`409 RESOURCE_IN_USE`) while any `DRAFT`, `SUBMITTED` or `PARTIALLY_RECEIVED` purchase
order references the supplier; soft-deleting frees `code` and `gstin` while historical orders keep
the supplier label. Audited: `SUPPLIER_CREATED`, `_UPDATED`, `_STATUS_CHANGED`, `_DELETED`.

Purchase orders (Phase 12A). `POST /purchase-orders` takes
`{"poNumber": "PO-2026-0001", "supplierId": 1, "orderDate": "2026-12-07", "expectedDeliveryDate": "2026-12-09", "notes": "...", "submit": false, "items": [{"fuelCategoryId": 1, "quantityLitres": 5000, "unitPrice": 95.00, "taxRate": 18}]}`.
`poNumber` is optional (auto-generated from `purchase_order_number_seq` as `PO-<year>-<seq>` when
omitted); `orderDate` defaults to today in the business zone; `taxRate` defaults to `0.00`.
Unknown supplier/fuel or duplicate `fuelCategoryId` lines return 422; inactive supplier
(`SUPPLIER_INACTIVE`) or inactive fuel (`FUEL_CATEGORY_INACTIVE`) return 409. `PUT /purchase-orders/{id}`
replaces details and items while `DRAFT` (409 `ORDER_NOT_EDITABLE` afterwards). `PATCH /purchase-orders/{id}/status`
allows `DRAFT → SUBMITTED` / `CANCELLED` and `SUBMITTED → CANCELLED` (requiring `reason` of 3–500
chars when cancelling; invalid transitions return 409 `INVALID_STATUS_TRANSITION`). Audited:
`PURCHASE_ORDER_CREATED`, `_UPDATED`, `_SUBMITTED`, `_CANCELLED`.

Fuel purchases (Phase 12B). `POST /fuel-purchases` takes
`{"supplierId": 1, "purchaseOrderId": 1, "fuelCategoryId": 1, "tankId": 1, "invoiceNumber": "IOCL/26/001", "invoiceDate": "2026-12-07", "quantityLitres": 4000, "unitPrice": 95.00, "taxRate": 18.00, "paymentStatus": "UNPAID", "paidAmount": 0, "paymentReference": "...", "notes": "..."}`.
`purchaseOrderId` is optional (ad-hoc direct receipts leave it `null`); `fuelCategoryId` defaults
to the tank's fuel when omitted; `invoiceDate` defaults to today in the business zone; `taxRate`
defaults to `0.00`; `paymentStatus` defaults to `UNPAID`. Receiving atomically saves the invoice
(unique per `(supplierId, invoiceNumber)`), adds stock to the locked tank, appends a `PURCHASE`
row (`referenceType="FUEL_PURCHASE"`) to the tank's ledger, and moves any linked PO through
`PARTIALLY_RECEIVED` → `RECEIVED`. Returns 422 on unknown ids or invalid payment inputs, and 409
on `SUPPLIER_INACTIVE`, `PO_SUPPLIER_MISMATCH`, `ORDER_NOT_RECEIVABLE`, `PO_FUEL_MISMATCH`,
`PO_QUANTITY_EXCEEDED`, `TANK_FUEL_MISMATCH`, `FUEL_CATEGORY_INACTIVE`, `TANK_INACTIVE`,
`CAPACITY_EXCEEDED`, `INVALID_PAYMENT_AMOUNT`, or `DUPLICATE_RESOURCE`. `PATCH /fuel-purchases/{id}/payment-status`
takes `{"paymentStatus": "PARTIALLY_PAID", "paidAmount": 200000.00, "paymentReference": "NEFT-1"}`
(with `paidAmount` optional and auto-settled when `PAID`), rejecting downgrades from `PAID` with
409 `INVALID_PAYMENT_TRANSITION`. Audited: `FUEL_PURCHASE_RECEIVED`, `FUEL_PURCHASE_PAYMENT_UPDATED`.

### Sales and payments — Phases 13A–13C

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| POST | `/sales` ✅ | Record multi-nozzle sale with split payments (`Idempotency-Key` header optional) (13A–13C) | `SALE_RECORD` (SA, A, M, E) |
| GET | `/sales` ✅ | Sales history (`customerId`, `shiftId`, `fuelCategoryId`, `status`, `from`, `to`, `q`; `businessDate` inclusive) (13A) | `SALE_READ` (SA, A, M, E own) |
| GET | `/sales/daily-summary` ✅ | Totals by fuel category and payment method (`?date=`, default today) (13B) | `SALE_READ_ALL` (SA, A, M) |
| GET | `/sales/{id}` ✅ | Sale details with items and payments (13A) | `SALE_READ` (SA, A, M; E own) |
| GET | `/sales/{id}/receipt` ✅ | Structured receipt with formatted 44-column POS text (13B) | `SALE_READ` (SA, A, M; E own) |
| POST | `/sales/{id}/cancel` ✅ | Cancel with reason (reverses stock with `SALE_REVERSAL`, audited) (13C) | `SALE_CANCEL` (SA, A, M) |

Sales & payments (Phases 13A–13C). `POST /sales` takes
`{"customerId": null, "customer": {"name": "Rohan", "phone": "9876543210", "email": "...", "vehicleNumber": "MH12AB1234"}, "shiftId": 1, "businessDate": "2026-12-08", "items": [{"nozzleId": 1, "quantityLitres": 10.000}], "payments": [{"method": "CASH", "amount": 500.00}, {"method": "UPI", "amount": 555.00, "referenceNumber": "UTR-1234"}]}`.
Unit prices come exclusively from `fuel_categories` at transaction time and are locked into
`sale_items`. Tank and nozzle rows lock in ascending ID order; returns 422 on invalid fields or
`PAYMENT_MISMATCH` (`sum(payments) != totalAmount`), and 409 on `INSUFFICIENT_STOCK`,
`NOZZLE_NOT_IN_SERVICE`, `FUEL_CATEGORY_INACTIVE`, or `IDEMPOTENCY_KEY_REUSE`. Repeating the same
`Idempotency-Key` with an identical payload replays `200 OK` without dispensing twice; `TransientDataAccessException`
deadlocks/serialization failures retry automatically up to 3 times. `POST /sales/{id}/cancel`
requires `{"reason": "..."}` (3–500 chars), restores fuel via `SALE_REVERSAL` ledger entries (409
`CAPACITY_EXCEEDED` if full, `INVALID_STATUS_TRANSITION` if already cancelled). Audited:
`SALE_RECORDED`, `SALE_CANCELLED`. Also completes meter-reading discrepancy reconciliation
(`recordedSalesLitres`, `salesVarianceLitres` on `/meter-readings` & `/meter-readings/discrepancies`)
and prevents deleting fuel categories referenced by `sale_items`.

### Employees — Phase 14

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET / POST | `/employees` | Search (`q`, `designation`, `status`) / add | SA, A, M |
| GET / PUT | `/employees/{id}` | Profile / update | SA, A, M; E own (read) |
| PATCH | `/employees/{id}/status` | Employment status | SA, A |
| GET | `/employees/{id}/history` | Change history | SA, A |

### Attendance and shifts — Phases 15A–15B

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET / POST | `/shifts` | List / create shifts | SA, A, M |
| PUT / DELETE | `/shifts/{id}` | Update / delete | SA, A |
| POST | `/attendance/check-in` | Check in for current shift | E (own), M |
| POST | `/attendance/check-out` | Check out | E (own), M |
| GET | `/attendance?date=` | Daily attendance board | SA, A, M |
| GET | `/attendance/me?month=` | Own monthly attendance | E |
| GET | `/attendance/employees/{id}?month=` | Monthly attendance of an employee | SA, A, M |

### Leave — Phases 16A–16B

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET / POST | `/leave-types` | List / create | SA, A, M (read), SA, A (create) |
| PUT | `/leave-types/{id}` | Update | SA, A |
| GET | `/leave-balances/me` | Own balances | E |
| GET | `/employees/{id}/leave-balances` | Balances of an employee | SA, A, M |
| POST | `/leave-requests` | Apply (overlap and balance checks) | E |
| GET | `/leave-requests` | All requests (`status=PENDING` for queue) | SA, A, M |
| GET | `/leave-requests/me` | Own requests | E |
| POST | `/leave-requests/{id}/approve` | Approve | SA, A, M |
| POST | `/leave-requests/{id}/reject` | Reject with comment | SA, A, M |
| POST | `/leave-requests/{id}/cancel` | Cancel own pending request | E own |
| GET | `/leave-calendar?month=` | Approved leaves calendar | SA, A, M |
| GET | `/notifications/me` | Own notifications | Any authenticated |
| PATCH | `/notifications/{id}/read` | Mark as read | Own |

### Feedback and complaints — Phase 17

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| POST | `/feedback` | Submit rating and comments | C, E |
| GET | `/feedback` | List feedback | SA, A, M |
| GET | `/feedback/analytics` | Average rating, distribution, trend | SA, A, M |
| GET / POST | `/complaint-categories` | List / create | Any (read), SA, A (create) |
| POST | `/complaints` | Register complaint | C, E |
| GET | `/complaints` | List (`status`, `category`, `assignedTo`) | SA, A, M; C own |
| GET | `/complaints/{id}` | Details | SA, A, M; C own |
| PATCH | `/complaints/{id}/assign` | Assign to employee | SA, A, M |
| PATCH | `/complaints/{id}/status` | Move through workflow | SA, A, M |
| POST | `/complaints/{id}/responses` | Admin response | SA, A, M |

### Expenses — Phase 18

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET / POST | `/expense-categories` | List / create | SA, A, M |
| GET / POST | `/expenses` | List / record expense | SA, A, M |
| GET / PUT / DELETE | `/expenses/{id}` | Details / update / delete while pending | SA, A, M |
| POST | `/expenses/{id}/approve` | Approve | SA, A |
| POST | `/expenses/{id}/reject` | Reject | SA, A |
| GET | `/expenses/monthly-summary?month=` | Totals by category | SA, A, M |

### Dashboard — Phase 19

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/dashboard/summary?from=&to=` | KPIs: sales today/month, revenue, employees present/absent, pending leaves and complaints, low stock | SA, A, M |
| GET | `/dashboard/sales-trend?from=&to=&granularity=` | Revenue series for charts | SA, A, M |
| GET | `/dashboard/fuel-wise-sales?from=&to=` | Litres and revenue per fuel | SA, A, M |
| GET | `/dashboard/recent-transactions` | Latest sales | SA, A, M |
| GET | `/dashboard/me` | Employee's own dashboard | E |

### Reports and exports — Phases 20A–20B

Every report accepts `from`, `to` and `format=json|csv|xlsx` (default `json`).
CSV/XLSX responses are file downloads with `Content-Disposition: attachment`.

| Method | Path | Description | Access |
|--------|------|-------------|--------|
| GET | `/reports/sales?period=DAILY\|WEEKLY\|MONTHLY\|ANNUAL` | Sales report | SA, A, M |
| GET | `/reports/fuel-wise-sales` | Fuel-wise sales | SA, A, M |
| GET | `/reports/revenue` | Revenue by payment method and period | SA, A |
| GET | `/reports/purchases` | Purchase report | SA, A, M |
| GET | `/reports/inventory` | Stock positions and ledger reconciliation | SA, A, M |
| GET | `/reports/attendance` | Attendance report | SA, A, M |
| GET | `/reports/expenses` | Expense report | SA, A |
| GET | `/reports/profit-and-loss` | Revenue − purchase cost − expenses | SA, A |

## 4. Example: create a fuel category (Phase 9)

`POST /api/v1/fuel-categories` — requires `FUEL_CATEGORY_WRITE` (SA, A).

Request:

```json
{
  "name": "Petrol",
  "code": "PETROL",
  "pricePerLitre": 105.50,
  "description": "Regular petrol"
}
```

`201 Created`, `Location: /api/v1/fuel-categories/1`:

```json
{
  "success": true,
  "message": "Fuel category created successfully",
  "data": {
    "id": 1,
    "name": "Petrol",
    "code": "PETROL",
    "description": "Regular petrol",
    "pricePerLitre": 105.50,
    "active": true,
    "createdAt": "2026-11-16T10:00:00+05:30"
  },
  "timestamp": "2026-11-16T10:00:00+05:30"
}
```

Possible errors: `401` (no token), `403` (not SA/A), `409 DUPLICATE_RESOURCE` (code or name
exists), `422 VALIDATION_FAILED` (blank name, code not matching `^[A-Z0-9_]{2,20}$`,
price ≤ 0 or more than 2 decimal places).
