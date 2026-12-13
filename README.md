# iUEP Connect

A university portal for students, the ID office and faculty. Spring Boot backend, MariaDB, Redis, RabbitMQ, a separate email service, and a plain HTML/CSS/JavaScript frontend served by the backend.

| Who | What they can do | Sign in at |
| :--- | :--- | :--- |
| Student | Read posts from university Facebook pages, view grades, apply for an ID, track it, report it lost | `/login.html` |
| ID office | Review ID applications, move them through production, export the claimed history, manage admin accounts | `/admin.html` |
| Faculty | Add, edit and delete students and grades, import students from `.xlsx`, `.xls` or `.csv` | `/faculty.html` |

## Running it

You need Java 21 or newer, MariaDB 10.4+ or MySQL 8.0+, and [Docker Desktop](https://www.docker.com/products/docker-desktop/). On Windows, [XAMPP](https://www.apachefriends.org) covers the database.

1. Start the database server (XAMPP Control Panel, then **MySQL**). `start.bat` opens Docker Desktop itself; open it once by hand after installing to finish its setup.
2. Double-click `start.bat`. The first run downloads Maven, the dependencies and two container images.
3. The site opens at <http://localhost:3000>. Run `stop.bat` to shut it down.

The session cookie is marked `Secure`, so signing in works on `localhost` or over HTTPS, not from another device using this computer's IP address over plain HTTP.

## Demo accounts

| Account | Username | Password |
| :--- | :--- | :--- |
| ID office | `admin` | `admin123` |
| Faculty | `faculty` | `faculty123` |

These are seeded into an empty database. If someone has since changed a password, the new one applies.

All three portals share one session cookie, so signing in as staff signs the student out, and an open student page returns to the login page on its next load or action. To show a student and a staff member side by side, open one of them in a private window.

### Students

Four BSIT 3-E students (the developers) are seeded without accounts. Their subjects follow the BSIT curriculum and their grades are randomly generated.

| Student ID | Name | Birthday |
| :--- | :--- | :--- |
| `240475` | Jules Ian Cajandab Tomacas | June 8, 2006 |
| `235828` | Kent Jeanne Saradogan De Leon | November 21, 2000 |
| `244556` | Keniel Drew Dimaculangan De Asis | December 20, 2005 |
| `244530` | Jovan Pabia Atencio | February 5, 2006 |

To sign up, enter a student ID and birthday on the Sign Up page, verify an email address you can read, then choose a username and password. Each student ID can register once. For another fresh one, add a student from the faculty portal. There is no link to the university's records, so any other ID is rejected.

Signup limits:

- A correct birthday gives 30 minutes to finish.
- Five wrong birthdays lock that student ID for 24 hours.
- A code stops working after five wrong guesses, and an email address can be sent five codes per 15 minutes.
- Restarting the server clears signups in progress and the birthday lockouts.

## How the parts fit

```
iUEP app ──event──> RabbitMQ ──> email service ──> SMTP
   │                    └─ failed or expired ─> dead letter queue
   ├──> Redis (cache)
   └──> MariaDB
```

- The app publishes an event when someone asks for a verification code and when the ID office changes an application's status. `email-service/` turns each event into an email.
- A failed email is tried three times, then moved to the queue `iuep.email.dead`. A code that expires while waiting goes there too.
- Posts and courses are cached in Redis for 10 minutes. The posts cache is cleared when the scraper saves a post.
- The RabbitMQ page at <http://localhost:15672> shows the queues and the dead letters. Sign in with `iuep` / `iuep-dev`.
- Redis and RabbitMQ accept connections from this computer only.

Logs are written to `logs/`, with email addresses masked.

## Configuration

Everything is optional. Copy `.env.example` to `.env` next to `start.bat` and fill in what you need. `.env` is git-ignored.

| Setting | Purpose |
| :--- | :--- |
| `APIFY_TOKEN` | Fetches Facebook posts through Apify |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | Sends verification codes. For Gmail, use an [App Password](https://myaccount.google.com/apppasswords) |
| `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | RabbitMQ login, default `iuep` / `iuep-dev`. Set when RabbitMQ first starts; to change it later run `docker compose down -v`, which also drops queued email |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_FROM` | Another mail server (default `smtp.gmail.com`, port 587). For SSL on 465, also set `SMTP_SSL=true` and `SMTP_STARTTLS=false` |
| `PORT` | Default `3000` |
| `JWT_SECRET` | Signs login sessions. The built-in default is public, so set your own outside a local demo |

Without SMTP settings no email is sent, and the verification code is printed in the **iUEP Email** window instead. With settings that do not work, the email ends up in the dead letter queue and no code is shown.

### Facebook posts

The scraper runs about a minute after startup and checks each page at most once a day. The first run takes the latest 5 posts per page, later runs only newer ones, and a failed page is retried after at least 15 minutes. **Apify bills for these runs.** To stop them, leave `APIFY_TOKEN` empty or set `SCRAPER_ENABLED = false` in [`ScraperService.java`](backend/src/main/java/com/iuep/service/ScraperService.java). Posts already stored stay visible.

## Database

On a local server, `start.bat` creates the `iuep` database and a passwordless `iuep` user (local connections only) if they are missing. The app then creates or upgrades the tables, seeds missing data and checks the result. If the database can't be reached or any of that fails, iUEP does not start.

To create them by hand, or to reset the `iuep` user's password to `DB_PASSWORD`:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\db.ps1 setup
```

| Setting | Default |
| :--- | :--- |
| `DB_HOST`, `DB_PORT` | `127.0.0.1`, `3306` |
| `DB_NAME`, `DB_USER` | `iuep`, `iuep` |
| `DB_PASSWORD` | none (set one on any shared or hosted server) |
| `DB_ADMIN_USER`, `DB_ADMIN_PASSWORD` | `root`, empty (used only to create the database) |
| `DB_BIN` | folder containing `mysql.exe`, if it isn't found automatically |
| `DB_URL` | full JDBC URL, replacing host, port and name |

ID photos, CORs and profile pictures are files in `uploads/`; the database stores only their paths. Back up the two together.

### Schema changes

[Flyway](https://flywaydb.org) runs the scripts in `backend/src/main/resources/db/migration` on startup, and Hibernate only checks that the entities match. To change the schema, add the next `V<number>__description.sql` there. Don't edit a script that has already run.

A database created before the migrations is upgraded in place on the next start. **Back up the database and `uploads/` first**, because a schema change that fails partway is not rolled back. If a row breaks one of the new rules (a grade for a student who doesn't exist, two students with the same username), startup stops before changing that data and lists what to correct.

### XAMPP table damage

XAMPP's MariaDB can write log messages into its own system tables when it runs without a visible console. The symptoms are `Table '...' is marked as crashed`, or MySQL stopping right after it starts.

To prevent it, stop MySQL, add `console` on its own line under `[mysqld]` in `C:\xampp\mysql\bin\my.ini`, and start it again. Server messages then stop going to `mysql_error.log`.

To repair it, stop MySQL and back up `C:\xampp\mysql\data` first. Then run `aria_chk -r` on the damaged table's `.MAI` file in `data\mysql`. If that fails for the `db` table, copy `db.frm`, `db.MAD` and `db.MAI` from `C:\xampp\mysql\backup\mysql`. That resets per-database permissions, so run the setup command above again and re-grant any other users.

## Development

`start.bat` is what loads `.env`. When running Maven yourself, set any variables you need in the shell first, and start the containers. Docker Compose reads `.env` too, with stricter rules; if it rejects a line, use `docker compose --env-file NUL up -d`.

```powershell
docker compose up -d
```

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

```powershell
cd backend
.\mvnw.cmd -f ..\email-service\pom.xml spring-boot:run
```

Tests need the database server and the containers running. They use their own queues and Redis database. They create the `iuep_test` and `iuep_upgrade_test` databases and drop them afterwards. If the `iuep` user was set up before `iuep_upgrade_test` existed, run the setup command above once to grant it.

```powershell
cd backend
.\mvnw.cmd test
```

```powershell
cd backend
.\mvnw.cmd -f ..\email-service\pom.xml test
```

| Path | Contents |
| :--- | :--- |
| `backend/src/main/java/com/iuep` | API, security, scraper, seed data |
| `backend/src/main/resources/static` | Pages, styles and scripts |
| `email-service` | Sends the email the app queues |
| `docker-compose.yml` | Redis and RabbitMQ |
| `scripts` | Database setup and the launchers |
