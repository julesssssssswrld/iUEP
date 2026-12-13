# Capstone Requirement Gaps Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the Redis caching, RabbitMQ background work, dead letter queue, log masking, error logging, mocked API tests and live-update access control that the capstone requires.

**Architecture:** The existing Spring Boot app publishes events to RabbitMQ and caches public JSON responses in Redis. A second Spring Boot app, `email-service/`, consumes the events and sends the email. Redis and RabbitMQ run in Docker; MariaDB stays on XAMPP.

**Tech Stack:** Java 21, Spring Boot 3.5.0 (Web, Security, JPA, WebSocket, AMQP, Data Redis, Mail), JUnit 5, Mockito, MockRestServiceServer, Docker Compose.

**Spec:** `docs/superpowers/specs/2026-12-13-requirement-gaps-design.md`

## Global Constraints

- Branch `feat/requirement-gaps`. No `Co-Authored-By` or "Generated with" lines for Claude in any commit.
- Work from the repo root. Tasks 1-3 need only XAMPP's MariaDB. Tasks 4-7 also need Docker Desktop running.
- Backend tests are run as follows, because this computer's `.env` sets `DB_USER`. `<Test>` is a class name; leave out `-Dtest` to run all.

```powershell
Get-Content .env | Where-Object { $_ -match '^\s*DB_[A-Z_]+=' } | ForEach-Object { $k,$v = $_ -split '=',2; [Environment]::SetEnvironmentVariable($k.Trim(),$v) }
cd backend; .\mvnw.cmd test "-Dtest=<Test>"; cd ..
```

- Email service tests: `cd backend; .\mvnw.cmd -f ..\email-service\pom.xml test; cd ..`
- Before this work the backend has 96 passing tests. They must keep passing.
- Tests never send real email, never call Apify, and never use the running app's queues (`iuep.messaging.prefix=test.`) or cache (Redis database `1`).
- Existing API responses keep their shape.
- Comments describe what code does or why. No comments about the editing process.

**Messaging contract** (both programs declare all of it, with identical arguments, each name prefixed with `iuep.messaging.prefix`, default empty):

| Name | Declaration |
| :--- | :--- |
| `iuep.events` | durable topic exchange |
| `iuep.events.dead` | durable direct exchange |
| `iuep.email` | durable queue, args `x-dead-letter-exchange=<prefix>iuep.events.dead`, `x-dead-letter-routing-key=email` |
| `iuep.email.dead` | durable queue, bound to `iuep.events.dead` with key `email` |

`iuep.email` is bound to `iuep.events` with keys `otp.requested` and `id.status.changed`. Messages are persistent JSON objects with `messageId` equal to `eventId`.

| Routing key | Fields |
| :--- | :--- |
| `otp.requested` | `eventId`, `occurredAt`, `to`, `code`, `purpose`, `expiresInMinutes` (number) |
| `id.status.changed` | `eventId`, `occurredAt`, `to`, `studentName`, `status`, `reason` (may be null) |

## Review Focus

- A send that fails for good: the verification code must not appear in any log, including Spring AMQP's own "retries exhausted" output (Task 6).
- A client subscribing to `/topic/**`, `/topic/status/*` or another student's ID must receive nothing (Task 2).
- Redis stopped while the app runs: pages still load from the database (Task 4).
- RabbitMQ stopped while the app runs: a status change still saves, and a code request shows an error (Task 5).
- Post text with `ñ` or emoji reads the same from the cache as from the database (Task 4).

---

### Task 1: Log masking and error logging

**Files:**
- Create: `backend/src/main/java/com/iuep/logging/Mask.java`, `backend/src/main/java/com/iuep/logging/EmailMaskingConverter.java`, `backend/src/main/resources/logback-spring.xml`
- Modify: `exception/GlobalExceptionHandler.java`, `security/RateLimitFilter.java`, `service/FacultyService.java`, `service/IdApplicationService.java`, `service/UploadCleanupService.java`, `.gitignore`, `backend/src/main/resources/application.properties`, `backend/src/test/resources/config/application.properties`
- Test: `backend/src/test/java/com/iuep/logging/MaskTests.java`, `backend/src/test/java/com/iuep/LoggingTests.java`, `backend/src/test/java/com/iuep/exception/GlobalExceptionHandlerTests.java`

**Interfaces:**
- Produces: `public final class Mask` with `static String emails(String text)`, `static String ids(String text)`, `static String ip(String address)`. `EmailMaskingConverter extends ch.qos.logback.core.pattern.CompositeConverter<ILoggingEvent>`, registered as conversion word `mask`. Task 6 copies the converter.

- [ ] **Step 1: Write the failing tests**

```java
// MaskTests
assertThat(Mask.emails("to Jules.Ian+x@gmail.com and a@uep.edu.ph")).isEqualTo("to J***@gmail.com and a***@uep.edu.ph");
assertThat(Mask.ids("/api/users/240475 240475_photo_1765600000000.jpg")).isEqualTo("/api/users/2404** 2404**_photo_1765600000000.jpg");
assertThat(Mask.ip("192.168.1.24")).isEqualTo("192.168.1.***");
assertThat(Mask.ip("2001:db8::1")).isEqualTo("2001:db8:***");
assertThat(Mask.ip("unknown")).isEqualTo("***");

// LoggingTests: @SpringBootTest, @ExtendWith(OutputCaptureExtension.class)
log.warn("contact {}", "secret.person@example.com", new IllegalStateException("bad address other.person@example.com"));
assertThat(output).contains("s***@example.com", "o***@example.com", "IllegalStateException")
        .doesNotContain("secret.person@", "other.person@");

// LoggingTests: create student 990811 through POST /api/faculty/students with email masked.me@example.com
// and birthday 2004-05-12 (see NotificationOrderTests for the request), then read the audit row
assertThat(details).contains("email=m***@example.com", "bday=****-**-**").doesNotContain("2004-05-12", "masked.me");

// GlobalExceptionHandlerTests, MockMvc requests, each with its own X-Forwarded-For so the rate limiter stays out of the way
put("/api/auth/login")                                   -> 405
post("/api/auth/login") JSON body "{"                    -> 400
post("/api/auth/login") content type text/plain          -> 415
get("/api/nothing-here") with(user("1").roles("ADMIN"))  -> 404
// and, calling the handler directly with a request "GET /api/thing?secret=1" and new RuntimeException("boom")
assertThat(response.getStatusCode().value()).isEqualTo(500);
assertThat(output).contains("GET /api/thing", "RuntimeException: boom").doesNotContain("secret=1");
```

- [ ] **Step 2: Run them.** Expected: compile failure, `Mask` does not exist.

- [ ] **Step 3: Implement**
  - `Mask.emails` keeps the first character of the local part: `j***@domain`. Running it twice changes nothing.
  - `Mask.ids` turns every run of exactly six digits into the first four plus `**`.
  - `logback-spring.xml` includes Spring Boot's `defaults.xml`, `console-appender.xml` and `file-appender.xml`, and sets `CONSOLE_LOG_PATTERN` and `FILE_LOG_PATTERN` so the whole message and stack trace are inside `%mask(...%m%n%wEx)`.
  - `logging.file.name=${LOG_FILE:../logs/iuep.log}`; tests use `target/test-logs/iuep.log`. Add `logs/` to `.gitignore`.
  - Wrap the arguments of our own log calls: `Mask.ip(ip)` and `Mask.ids(path)` in `RateLimitFilter`; `Mask.ids(...)` around the student ID in `FacultyService` and `IdApplicationService`, and around file names and paths in `UploadCleanupService`.
  - Both `describe` methods in `FacultyService` write `email=` through `Mask.emails` and `bday=****-**-**`.
  - In `handleGeneral(Exception ex, HttpServletRequest request)`: an `ErrorResponse` keeps its own status; `HttpMessageNotReadableException` and `MethodArgumentTypeMismatchException` are 400; none of these log an error. Anything else is 500 and `log.error` with method, `Mask.ids(requestURI)` and the exception. Client errors answer `{"error": "Bad request."}` (404: `"Not found."`), and `NoResourceFoundException` keeps its current handler.

- [ ] **Step 4: Run the three test classes, then all backend tests.** Expected: PASS.
- [ ] **Step 5: Commit** `feat: mask personal data in logs and log server errors`

---

### Task 2: Access control for live updates

**Files:**
- Create: `backend/src/main/java/com/iuep/security/SubscriptionGuard.java`
- Modify: `config/WebSocketConfig.java`
- Test: `backend/src/test/java/com/iuep/security/SubscriptionGuardTests.java`, `backend/src/test/java/com/iuep/LiveUpdateAccessTests.java`

**Interfaces:**
- Produces: `@Component public class SubscriptionGuard implements ChannelInterceptor`, `Message<?> preSend(Message<?> message, MessageChannel channel)` returning `null` to drop a frame.

- [ ] **Step 1: Write the failing tests**

`SubscriptionGuardTests` builds frames with `StompHeaderAccessor.create(command)`, sets destination and user (`UsernamePasswordAuthenticationToken` with `ROLE_...`), and asserts:

| Command | User | Destination | Result |
| :--- | :--- | :--- | :--- |
| SUBSCRIBE | admin | `/topic/admin` | passes |
| SUBSCRIBE | student 240475 | `/topic/status/240475` | passes |
| SUBSCRIBE | student 240475 | `/topic/admin`, `/topic/status/235828`, `/topic/**`, `/topic/status/*` | dropped |
| SUBSCRIBE | faculty | `/topic/admin` | dropped |
| SUBSCRIBE | admin | `/topic/status/240475` | dropped |
| SUBSCRIBE | none | `/topic/admin` | dropped |
| SEND | admin | `/topic/admin` | dropped |
| CONNECT | none | - | passes |

`LiveUpdateAccessTests` (`@SpringBootTest(webEnvironment = RANDOM_PORT)`) connects a `WebSocketStompClient` over `StandardWebSocketClient` to `ws://localhost:{port}/ws/websocket`, subscribes to `/topic/admin`, and calls `NotificationService.notifyAdmins` every 200 ms:
- `adminWithSessionCookieReceivesUpdates`: handshake header `Cookie: iUEP_token=<jwtUtil.generateAdminToken(1L, "admin")>`; a message arrives within 5 s.
- `anonymousReceivesNothing`: no cookie; nothing arrives within 1 s and the session stays connected.
- `foreignOriginIsRefused`: header `Origin: http://evil.example`; connecting fails.

- [ ] **Step 2: Run them.** Expected: compile failure, then anonymous and foreign-origin cases fail.
- [ ] **Step 3: Implement.** `SubscriptionGuard` compares destinations exactly (no pattern matching) and drops silently, so the page does not enter `ws-client.js`'s reconnect loop. Register it in `configureClientInboundChannel` and remove `setAllowedOriginPatterns("*")`.
- [ ] **Step 4: Run both classes and all backend tests.** Expected: PASS.
- [ ] **Step 5: Commit** `fix: require sign-in for live update channels`

---

### Task 3: Mocked tests for Apify

**Files:**
- Test: `backend/src/test/java/com/iuep/service/ScraperApiTests.java`

- [ ] **Step 1: Write the tests.** A plain unit test: `new ScraperService(mock(FbPostRepository.class), mock(ScrapeLogRepository.class))`; set `apifyToken=test-token`, `actorId=apify~facebook-posts-scraper`, `baseUrl=http://apify.test` with `ReflectionTestUtils.setField`; bind `MockRestServiceServer.createServer(...)` to the `restTemplate` field; call `forceScrape("cs")`.
  - `savesThePostsApifyReturns`: expect one POST to a URL starting `http://apify.test/v2/acts/apify~facebook-posts-scraper/run-sync-get-dataset-items` with `Authorization: Bearer test-token`; answer `[{"postId":"1","text":"Hello","pageName":"CS","time":1767225600}]`. Assert `success` true, `postsScraped` 1, and the saved `FbPost` has `fbPostId` `1`, `postText` `Hello`, `pageName` `CS`, `postDate` `2026-01-01T00:00:00Z`, `department` `cs`.
  - `anAccountErrorPausesScraping`: answer 401; `success` false, `isPaused()` true, nothing saved.
  - `aRateLimitPausesScraping`: answer 429; same assertions.
- [ ] **Step 2: Run them.** Expected: PASS, since this covers existing behavior.
- [ ] **Step 3: Commit** `test: cover the Apify calls with a mock server`

---

### Task 4: Containers and Redis caching

**Files:**
- Create: `docker-compose.yml`, `backend/src/main/java/com/iuep/cache/ApiCache.java`
- Modify: `.env.example`, `backend/pom.xml`, both `application.properties`, `controller/PostController.java`, `controller/CourseController.java`, `service/ScraperService.java`
- Test: `backend/src/test/java/com/iuep/ApiCacheTests.java`, `backend/src/test/java/com/iuep/cache/ApiCacheFallbackTests.java`; update the constructor calls in `ScraperDateTests` and `ScraperApiTests`

**Interfaces:**
- Produces: `@Component public class ApiCache` with `String json(String key, Supplier<?> load)` and `void clear(String prefix)`; constructor `ApiCache(StringRedisTemplate redis, ObjectMapper mapper)`; TTL 10 minutes. `ScraperService(FbPostRepository, ScrapeLogRepository, ApiCache)`.

- [ ] **Step 1: Add the containers**

```yaml
name: iuep
services:
  redis:
    image: redis:7-alpine
    ports: ["127.0.0.1:6379:6379"]
    mem_limit: 128m
    healthcheck: { test: ["CMD", "redis-cli", "ping"], interval: 5s, timeout: 3s, retries: 20 }
  rabbitmq:
    image: rabbitmq:4-management-alpine
    hostname: rabbitmq
    ports: ["127.0.0.1:5672:5672", "127.0.0.1:15672:15672"]
    environment:
      RABBITMQ_DEFAULT_USER: ${RABBITMQ_USER:-iuep}
      RABBITMQ_DEFAULT_PASS: ${RABBITMQ_PASSWORD:-iuep-dev}
    volumes: ["rabbitmq-data:/var/lib/rabbitmq"]
    mem_limit: 512m
    healthcheck: { test: ["CMD", "rabbitmq-diagnostics", "-q", "check_port_connectivity"], interval: 10s, timeout: 10s, retries: 20, start_period: 30s }
volumes:
  rabbitmq-data:
```

Add commented `# RABBITMQ_USER=iuep` and `# RABBITMQ_PASSWORD=change_me` to `.env.example`.
Run: `docker compose up -d --wait` then `docker compose ps`. Expected: both `healthy`.

- [ ] **Step 2: Write the failing tests** (`ApiCacheTests` clears both prefixes before each test)
  - `postsAreServedFromRedisUntilCleared`: insert a `cs` post with text `Señor 🎓 one` (SQL as in `StoredDataTests`); `GET /api/posts?dept=cs` contains it; update the text in the database to `two`; the next GET still returns `Señor 🎓 one`; after `cache.clear("iuep:posts:")` it returns `two`.
  - `coursesAreCached`: after `GET /api/courses` and `GET /api/courses/bsit`, `redis.hasKey("iuep:courses:all")` and `("iuep:courses:BSIT")` are true and `redis.getExpire` is between 1 and 600.
  - `unknownKeysAreNotStored`: `GET /api/posts?dept=nope` is `[]` and `GET /api/courses/NOPE` is 404; neither key exists.
  - `ApiCacheFallbackTests.redisDownServesFromTheDatabase`: a `StringRedisTemplate` mock whose `opsForValue()` and `keys()` throw `RedisConnectionFailureException`; `json("k", () -> List.of(1))` returns `[1]` and `clear("k")` does not throw.
  - In `ScraperApiTests.savesThePostsApifyReturns`, also `verify(cache, atLeastOnce()).clear("iuep:posts:")`.
- [ ] **Step 3: Run them.** Expected: compile failure.
- [ ] **Step 4: Implement**
  - `pom.xml`: `spring-boot-starter-data-redis`. Properties: `spring.data.redis.host=${REDIS_HOST:127.0.0.1}`, `port=${REDIS_PORT:6379}`, `database=0`, `timeout=1s`, `connect-timeout=1s`, `repositories.enabled=false`; test config `database=1`.
  - `ApiCache` serializes with the application's `ObjectMapper`, catches `DataAccessException` with a warning, lets exceptions from `load` through, and clears both prefixes on `ApplicationReadyEvent`.
  - Controllers return `ResponseEntity<byte[]>` (UTF-8, `application/json`). Keys: `iuep:posts:all`, `iuep:posts:<dept>` only for `getDepartmentKeys()`, `iuep:courses:all`, `iuep:courses:<CODE>`. Other departments skip the cache. `scrapeIfStale` is still called on every posts request.
  - `ScraperService.upsertPost` calls `cache.clear("iuep:posts:")` after saving.
- [ ] **Step 5: Run all backend tests.** Expected: PASS.
- [ ] **Step 6: Commit** `feat: cache posts and courses in Redis`

---

### Task 5: Publish email events from the backend

**Files:**
- Create: `backend/src/main/java/com/iuep/messaging/MessagingConfig.java`, `messaging/EventPublisher.java`
- Modify: `backend/pom.xml`, both `application.properties`, `service/OtpService.java`, `service/AdminService.java`, `backend/src/test/java/com/iuep/TestDatabaseLifecycle.java`
- Delete: `service/EmailDispatchService.java`, `config/AsyncConfig.java`
- Test: `backend/src/test/java/com/iuep/EventPublishingTests.java`, `backend/src/test/java/com/iuep/EventFailureTests.java`

**Interfaces:**
- Produces: `EventPublisher.otpRequested(String to, String code, String purpose, int expiresInMinutes)` and `EventPublisher.idStatusChanged(String to, String studentName, String status, String reason)`, both `void`, throwing `org.springframework.amqp.AmqpException`. `MessagingConfig` declares the messaging contract from Global Constraints and a `Jackson2JsonMessageConverter`.

- [ ] **Step 1: Write the failing tests**

`EventPublishingTests` purges `test.iuep.email` before each test and reads it with `rabbitTemplate.receive("test.iuep.email", 5000)`.
  - `aRecoveryCodeRequestPublishesAnEvent`: register a student, call `send-otp-for-recovery` (helpers as in `PasswordResetSecurityTests`). Assert routing key `otp.requested`, delivery mode persistent, expiration `600000`, `messageId` equals body `eventId`, `to` is the account email, `purpose` `password_reset`, `code` equals the stored code.
  - `aStatusChangePublishesOneEvent`: create the application as `NotificationOrderTests` does, then `PATCH /api/admin/applications/{id}/status` with `{"status":"completed"}` as `user("1").roles("ADMIN")`. Assert routing key `id.status.changed`, `to`, `studentName` equal to the first name, `status` `completed`, no expiration. The same request again publishes nothing.
  - `aStudentWithoutEmailGetsNoEvent`: status change succeeds, queue stays empty.

`EventFailureTests` uses `@MockitoBean EventPublisher` throwing `new AmqpConnectException(new IOException("down"))`:
  - `aStatusChangeSavesWhenTheQueueIsDown`: 200, and the row has the new status.
  - `aCodeRequestFailsVisiblyWhenTheQueueIsDown`: 503 with `$.error` `We couldn't send the code right now. Please try again in a moment.`

- [ ] **Step 2: Run them.** Expected: compile failure.
- [ ] **Step 3: Implement**
  - `pom.xml`: add `spring-boot-starter-amqp`, remove `spring-boot-starter-mail`. Remove the `spring.mail.*` and `app.mail.*` properties from both configs.
  - Properties: `spring.rabbitmq.host=${RABBITMQ_HOST:127.0.0.1}`, `port=${RABBITMQ_PORT:5672}`, `username=${RABBITMQ_USER:iuep}`, `password=${RABBITMQ_PASSWORD:iuep-dev}`, `connection-timeout=5s`, `iuep.messaging.prefix=`; test config prefix `test.`.
  - `EventPublisher` sends a `Map` (no class type needed by the consumer), sets `messageId`, persistent delivery, and for codes `expiration` = minutes × 60000.
  - `OtpService` calls `otpRequested`; on `AmqpException` it logs the error and throws `ApiException(SERVICE_UNAVAILABLE, <message above>)`.
  - `AdminService.updateApplicationStatus` publishes after `appRepo.save` only when the status differs from before and the student's email is not blank; `AmqpException` is logged with `Mask.ids(studentId)` and swallowed.
  - `TestDatabaseLifecycle` deletes `test.iuep.email`, `test.iuep.email.dead` and both `test.` exchanges at session open and close, using `com.rabbitmq.client.ConnectionFactory`; an unreachable broker throws an `IllegalStateException` saying to run `docker compose up -d`.
- [ ] **Step 4: Run all backend tests; search for leftovers** (`EmailDispatch`, `AsyncConfig`, `@Async`, `spring.mail`, `app.mail` under `backend/`). Expected: PASS, no matches.
- [ ] **Step 5: Commit** `feat: publish email events to RabbitMQ`

---

### Task 6: Email service with a dead letter queue

**Files:**
- Create under `email-service/`: `pom.xml`, `src/main/java/com/iuep/email/{EmailServiceApplication, MessagingConfig, EmailComposer, EmailListener, DeadLetterRecoverer, EmailMaskingConverter}.java`, `src/main/resources/{application.properties, logback-spring.xml}`, `src/test/resources/config/application.properties`
- Test: `email-service/src/test/java/com/iuep/email/{EmailComposerTests, EmailListenerTests, DeliveryTests}.java`

**Interfaces:**
- Consumes: the messaging contract; a copy of Task 1's `EmailMaskingConverter` with its email pattern inlined.
- Produces: `record Email(String to, String subject, String text)`; `static Email EmailComposer.compose(String routingKey, Map<String, Object> event)`; `void EmailListener.handle(Map<String, Object> event, String routingKey)` on queue `<prefix>iuep.email`; main class `com.iuep.email.EmailServiceApplication`.

Fixed wording:

| Case | Subject | Text |
| :--- | :--- | :--- |
| code | `iUEP Verification Code` | `Your verification code is: %s%n%nThis code expires in %d minutes.` |
| status | `Your iUEP ID application` | `Hello <studentName>,%n%n<sentence>` plus `%n%nReason: <reason>` when a reason is present |

| Status | Sentence |
| :--- | :--- |
| `uploaded` | `Your ID application is back in the queue for review.` |
| `received` | `The ID office received your application.` |
| `processing` | `Your ID is being produced.` |
| `completed` | `Your ID is ready for pickup.` |
| `claimed` | `Your ID was marked as claimed.` |
| `rejected` | `Your application was rejected.` |
| `lost` | `Your replacement request was approved.` |
| `lost_declined` | `Your replacement request was declined.` |

- [ ] **Step 1: Create the project.** `pom.xml` mirrors the backend's parent and Java version, with `spring-boot-starter-amqp`, `spring-boot-starter-mail`, `spring-boot-starter-json` and `spring-boot-starter-test`. Properties: the backend's RabbitMQ lines; the `spring.mail.*` and `app.mail.*` lines removed from the backend in Task 5; `spring.rabbitmq.listener.simple.retry.enabled=true`, `max-attempts=3`, `initial-interval=2s`, `multiplier=2`, `default-requeue-rejected=false`; `logging.file.name=${EMAIL_LOG_FILE:../logs/iuep-email.log}`. Test config: prefix `test.`, `initial-interval=100ms`, `spring.mail.username=test@example.com`, log file under `target/`.

- [ ] **Step 2: Write the failing tests**
  - `EmailComposerTests`: code event (`482913`, 10) gives the fixed subject and text; every status in the table gives its sentence; `rejected` with reason `Blurry photo` contains `Reason: Blurry photo`; an unknown routing key or status throws `IllegalArgumentException`.
  - `EmailListenerTests.withoutSmtpTheCodeIsPrintedAndNothingIsSent`: listener built with a blank SMTP username and a mock `JavaMailSender`; output contains `482913`; `verify(sender, never()).send(any(MimeMessage.class))`.
  - `DeliveryTests` (`@SpringBootTest`, `@MockitoBean JavaMailSender` returning `new MimeMessage((Session) null)`, output capture; purge both queues before each, delete the test queues and exchanges after all):
    - `aCodeEventIsMailed`: publish to `test.iuep.events`; `verify(sender, timeout(5000)).send(captured)` has the recipient, subject and code.
    - `threeFailuresEndInTheDeadLetterQueue`: `send` throws `new MailSendException("cannot reach secret.person@example.com")`; `verify(sender, timeout(10000).times(3))`; `receive("test.iuep.email.dead", 5000)` is not null; output contains `dead letter queue` and the event ID, and does not contain `482913` or `secret.person@`.
- [ ] **Step 3: Run them.** Expected: compile failure.
- [ ] **Step 4: Implement**
  - Listener takes `Map<String, Object>` and the received routing key header. Blank `spring.mail.username`: warn `SMTP is not configured; email not sent to {}. Code: {}` (status events: no code). Otherwise send with the from address and name logic of the old `EmailDispatchService`, and let failures throw.
  - `DeadLetterRecoverer implements MessageRecoverer` (a bean, picked up by Spring Boot): `log.error("Email {} moved to the dead letter queue: {}", messageId, rootCauseMessage)` then `throw new AmqpRejectAndDontRequeueException("Dead-lettered")`. It never logs the message or its body. If Spring's own logging of the rejection still shows the code, raise the level of that logger in `application.properties`; the test is the judge.
- [ ] **Step 5: Run the email service tests.** Expected: PASS.
- [ ] **Step 6: Commit** `feat: add the email service with a dead letter queue`

---

### Task 7: Start and stop scripts, README, end-to-end check

**Files:**
- Create: `scripts/run-email.cmd`
- Modify: `start.bat`, `stop.bat`, `README.md`

**Interfaces:**
- Consumes: `docker-compose.yml`, the `email-service` project, queue `iuep.email`.

- [ ] **Step 1: Scripts**
  - `run-email.cmd` mirrors `run-backend.cmd`: from `backend`, `call mvnw.cmd -f ..\email-service\pom.xml spring-boot:run`, with its own `IUEP_EMAIL_FAIL_FLAG`.
  - `start.bat`, after the database check: stop with `[ERROR] Docker is not running. Start Docker Desktop, then try again.` if `docker info` fails; then `docker compose up -d --wait`, stopping on failure. After the backend is healthy, start the window `iUEP Email` and wait (up to 5 minutes, watching the fail flag) until `docker compose exec -T rabbitmq rabbitmqctl -q list_queues name consumers` has a line matching `^iuep\.email\s+[1-9]`. Only then print that iUEP is up. Starting the email service after the backend keeps two Maven runs from downloading at once.
  - `stop.bat`: also end the `run-email.cmd` window the way it ends `run-backend.cmd`, then `docker compose stop` when Docker is running.
- [ ] **Step 2: README.** Docker Desktop in requirements; what now runs and on which ports; the verification code prints in the **iUEP Email** window; RabbitMQ page at <http://localhost:15672> and its default login; the dead letter queue; the RabbitMQ login is fixed when the volume is first created (`docker compose down -v` resets it and drops queued messages); tests need the containers; email service test command; `email-service/` and `logs/` in the layout table. Keep it short and plain.
- [ ] **Step 3: Run all tests of both programs.** Expected: PASS.
- [ ] **Step 4: End-to-end check.** `start.bat` loads `.env`, which may send real email and start a billed Apify scrape. So run both apps by hand in two shells with only the `DB_*` variables set (no `APIFY_TOKEN` or `SMTP_*`). Use a throwaway student added in the faculty portal, and delete that student afterwards.
  1. Sign up and reset the password; the codes print in the email service window.
  2. Stop the email service, change the application status as admin: `docker compose exec -T rabbitmq rabbitmqctl -q list_queues name messages` shows 1 in `iuep.email`. Start the service: it drops to 0.
  3. Restart the email service with `SMTP_HOST=127.0.0.1`, `SMTP_PORT=1`, `SMTP_USERNAME=x@example.com`, `SMTP_PASSWORD=x` and change a status: `iuep.email.dead` shows 1 after three tries.
  4. `GET /api/posts` twice, then `docker compose exec redis redis-cli keys "iuep:*"` lists the posts key.
  5. Search `logs/` and both windows for `@`: every address is masked.
  6. Open the admin dashboard signed in (updates arrive) and confirm the anonymous case is covered by `LiveUpdateAccessTests`.
- [ ] **Step 5: Run `start.bat` and `stop.bat`** after asking the user, because this uses their real `.env`. Expected: "iUEP is up" only after both apps are ready, and everything stops.
- [ ] **Step 6: Commit** `feat: run the containers and email service from start.bat`
