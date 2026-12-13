# Closing the capstone requirement gaps

## Intent

The capstone requires Redis caching, RabbitMQ background tasks, a dead letter queue, data masking in logs, error logging, mocked external APIs, and three or more integrated subsystems. iUEP has JWT, RBAC and bcrypt but lacks the rest. This work adds them so the code meets the requirements and each one can be shown at the live defense.

## Goals

- A separate email service that receives work from the main app only through RabbitMQ.
- Failed emails end up in a dead letter queue.
- Read-heavy endpoints are served from Redis.
- No full email address appears in any log.
- Server errors are logged.
- Apify and SMTP are tested with mocks.
- Live update channels require sign-in.

## Non-goals

- The case study paper, diagrams, test matrix and UAT survey.
- A screen for inspecting or resending dead letters. The RabbitMQ management page is enough.
- Splitting other subsystems into their own services.
- Moving MariaDB into Docker. It stays on XAMPP.
- Rewriting audit rows that are already stored.

## Anti-goals

- `start.bat` reporting success while the email service is down.
- A status change by the ID office that fails because email is unavailable.
- Tests that send real email, call Apify, or touch the running app's queues and cache.

## Constraints

- Windows, Java 21+, 8 GB of RAM.
- Docker Desktop is required on every computer that runs or tests the app.
- `start.bat` and `stop.bat` stay the only commands needed to run it.
- Existing API responses do not change shape.

## Approaches

| Approach | Trade-off |
| :--- | :--- |
| **Separate email service** (chosen) | Two programs that integrate through a queue. Costs a second app to build, start and test |
| Queues inside the one app | Less work, but a panel can still call it a single program |
| A service per subsystem | Rewrites an app that already works |

For running Redis and RabbitMQ: **Docker** (chosen) over native Windows installs, which each teammate would set up by hand, and over hosted free tiers, which would tie the demo to the internet.

## Design

```
iUEP app ──event──> RabbitMQ ──> email service ──> SMTP
   │                    └─ failed or expired ─> dead letter queue
   └──> Redis (posts, courses)
```

### Containers

`docker-compose.yml` in the project root runs Redis and RabbitMQ with the management page.

- Ports are bound to `127.0.0.1` only: 6379, 5672, 15672.
- RabbitMQ keeps its data in a named volume, with a fixed hostname, so queued messages survive a restart.
- Both containers have health checks and memory limits.
- The RabbitMQ user and password have local defaults and can be overridden in `.env`.

### Events and queues

| Name | Kind | Purpose |
| :--- | :--- | :--- |
| `iuep.events` | topic exchange | The main app publishes here |
| `iuep.email` | durable queue | Bound to `otp.requested` and `id.status.changed` |
| `iuep.email.dead` | durable queue | Receives messages from `iuep.email` through a dead letter exchange |

Both programs declare the same queues with the same arguments, so a message published before the email service has ever run is kept.

Messages are JSON and persistent:

| Event | Fields |
| :--- | :--- |
| `otp.requested` | `eventId`, `occurredAt`, `to`, `code`, `purpose`, `expiresInMinutes` |
| `id.status.changed` | `eventId`, `occurredAt`, `to`, `studentName`, `status`, `reason` |

The email service turns these into readable email, for example the status `completed` into "Your ID is ready for pickup". This is the data mapping example for the paper.

A code message expires after the code's own lifetime, so a code that can no longer be used is not sent.

### Main app

- Sign-up and password reset publish `otp.requested`. If publishing fails, the user is told the code could not be sent.
- A status change by the ID office publishes `id.status.changed` when the status actually changes and the student has an email address. If publishing fails, the change is still saved and the failure is logged.
- Events are published only after the data they describe is saved.
- The mail dependency, mail settings, `EmailDispatchService` and the async executor are removed.

### Email service

A second Spring Boot app in `email-service/`, with no web server and no database. It is built with the backend's Maven wrapper and reads the same SMTP settings from `.env`.

- A failed send is tried three times with growing delays, then the message goes to the dead letter queue and an error is logged with the event ID.
- Without SMTP settings it prints the verification code in its own window, as the backend does now. This is for local demos only.
- A failed send never logs the code.

### Caching

`GET /api/posts` (per department), `GET /api/courses` and `GET /api/courses/{code}` are cached in Redis for 10 minutes.

- The posts cache is cleared when the scraper saves a post.
- Both caches are cleared at startup.
- If Redis stops while the app is running, requests are answered from the database and a warning is logged.
- A request for posts still starts the stale-page scrape check when the answer comes from the cache.

### Logging and masking

Applies to both programs.

- Email addresses are masked in every log line, including exception messages (`j***@gmail.com`).
- Student IDs and IP addresses written by our own log calls are masked.
- New audit rows mask email addresses and birthdays.
- Logs also go to a git-ignored `logs/` folder.
- Unexpected errors are logged with the stack trace, method and path. No request bodies or query strings.
- Mistakes by the client, such as a wrong method or unreadable JSON, return 4xx instead of 500 and are not logged as errors.

### Live updates

- Subscribing to `/topic/admin` needs an admin session.
- Subscribing to `/topic/status/{id}` needs that student's session.
- Clients cannot send messages to any destination.
- Only the app's own origin may connect.

### Start and stop

`start.bat` opens Docker Desktop if it is not running, starts the containers and waits for them to be healthy, then starts the backend and the email service. It refuses to start if Docker or the database is not ready, and reports success only once the email service is reading its queue. If the email service does not come up, the backend is stopped again. `stop.bat` closes both apps and stops the containers.

### Tests

- Existing tests keep passing.
- Tests use the running containers with their own queue names and Redis database number, and remove their queues afterwards.
- Apify: a mocked HTTP server covers success, an account error and a rate limit.
- SMTP: a mocked mail sender covers success and repeated failure into the dead letter queue.
- Also covered: cache hit and clearing, the status email event, masking, error responses, and refused live subscriptions.

## Done when

1. With the email service stopped, a status change leaves a message in `iuep.email`. Starting the service sends it.
2. With a wrong SMTP password, a message lands in `iuep.email.dead` after three tries.
3. A repeated `GET /api/posts` is answered from Redis.
4. No log file or window shows a full email address.
5. A browser that is not signed in cannot receive admin updates.
6. Sign-up and password reset work end to end through `start.bat`.
7. All tests of both programs pass.

The README and `.env.example` describe the new setup.

## Left to the builder

Class and package names, container image versions, memory limits, retry delays, cache serialization, and how log masking is wired in.
