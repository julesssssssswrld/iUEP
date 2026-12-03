# iUEP Connect (Integrated University E-Portal)

iUEP Connect is an integrated student portal designed to streamline university services. It offers students a seamless way to request and preview their digital IDs, track their academic grades, and stay updated with the latest university announcements.

## Tech Stack

- **Backend:** Java Spring Boot (Spring Web, Spring Data JPA, Spring Security, WebSocket)
- **Database:** MariaDB / MySQL
- **Frontend:** Vanilla HTML, CSS, JavaScript
- **Integrations:** 
  - **Apify:** Facebook Posts Scraper for university news feeds
  - **SMTP (Spring Mail):** OTP and email verification (Gmail by default, configurable)

## Key Features

- **Student Dashboard:** View real-time updates and news scraped directly from relevant university Facebook pages.
- **Grades Portal:** Securely view and track academic progress across different semesters.
- **ID Generation:** Digital ID card preview and production request system using dynamic SVGs.
- **Admin Panel:** Administrative access to review ID production requests and audit history.

## Getting Started

### Prerequisites
- Java 21 or higher
- MariaDB 10.4+ or MySQL 8.0+ (on Windows, [XAMPP](https://www.apachefriends.org) is enough)
- Maven (the included wrapper downloads it)

### Running the Application

**Windows quick start:** double-click `start.bat` to launch the backend and open the site, and `stop.bat` to shut it down. For your own API keys, copy `.env.example` to `.env` in the project root and fill it in (`APIFY_TOKEN`, `SMTP_USERNAME`, `SMTP_PASSWORD`; everything is optional).

**Email (SMTP):** OTP emails are sent over SMTP. Defaults point at Gmail (`smtp.gmail.com:587`, STARTTLS), so set `SMTP_USERNAME` to your Gmail address and `SMTP_PASSWORD` to a Gmail [App Password](https://myaccount.google.com/apppasswords). Other settings: `SMTP_HOST`, `SMTP_PORT`, `SMTP_FROM`, and for implicit SSL on port 465 `SMTP_SSL=true` + `SMTP_STARTTLS=false`. If `SMTP_USERNAME` is unset, no email is sent and the OTP is only written to the server log (handy for local dev).

> **Hosting note:** some hosts block outbound SMTP (Render's free tier does, which is why this project previously moved to an HTTP email API). If you deploy there, use a paid instance or switch back to an HTTP provider.

### Database

Start the database server yourself first (XAMPP: open the Control Panel and start **MySQL**).

**No manual setup is needed on a local server:** if the database or its user is missing, `start.bat` creates the `iuep` database and the `iuep` user, which has no password and can only connect from the same computer. It never changes an existing password and never creates anything on a remote server. It **refuses to start iUEP** if the server is not running, the database cannot be created or opened, or the server version is unsupported.

To create the database by hand, or to reset the `iuep` user's password to `DB_PASSWORD`:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\db.ps1 setup
```

ID photos, CORs and profile pictures are saved as files in the `uploads` folder (the database holds only their links), so back up that folder together with the database.

The backend then creates any missing tables, seeds missing data and verifies it. If any step fails, the application exits and `start.bat` reports it. `/api/health` answers OK only after all of this has succeeded.

Optional `.env` settings (defaults in brackets): `DB_HOST` [`127.0.0.1`], `DB_PORT` [`3306`], `DB_NAME` [`iuep`], `DB_USER` [`iuep`], `DB_PASSWORD` [none; set one for any shared or hosted server], `DB_ADMIN_USER` [`root`] and `DB_ADMIN_PASSWORD` [empty] used only to create the database, `DB_BIN` (folder with `mysql.exe` if not found automatically), `DB_URL` (full JDBC URL, e.g. for a hosted server).

Hibernate adds new tables and columns on startup but never renames, removes or retypes existing ones. After such a change, drop the database; the next start recreates it with only the seeded data.

**Tests:** with the database server running and set up, `cd backend` and `.\mvnw.cmd test`. They create an `iuep_test` database and drop it when the run ends.

#### XAMPP table damage

On Windows, XAMPP's MariaDB can write its own log messages into its system tables when it is started without a visible console (the Control Panel appears to do this). Later it reports `Table '...db' is marked as crashed`, or MySQL stops right after starting. To prevent it, stop MySQL, add the line `console` under `[mysqld]` in `C:\xampp\mysql\bin\my.ini`, and start it again. Server messages then no longer go to `mysql_error.log`.

If a table is already damaged: back up `C:\xampp\mysql\data`, then with MySQL stopped run `aria_chk -r` on the named table's `.MAI` file in `data\mysql`. If that fails for the `db` table, copy `db.frm`, `db.MAD` and `db.MAI` from `C:\xampp\mysql\backup\mysql`; this resets per-database permissions to XAMPP's defaults, so run the setup command again (and re-grant any other users you had).

**Manual start:** (note that `.env` is only loaded by `start.bat`)

1. Clone the repository and navigate to the `backend` directory:
   ```bash
   cd backend
   ```

2. Run the application using the Maven wrapper:
   ```bash
   ./mvnw spring-boot:run
   ```
   *(For Windows: `.\mvnw.cmd spring-boot:run`)*

3. The application will start on `http://localhost:3000`.

### Deployment

This application is configured for deployment on **Render** using Docker. The `render.yaml` file defines the Web Service configuration. Render does not offer managed MySQL/MariaDB, so provide an external database through `DB_URL`, `DB_USER` and `DB_PASSWORD`; the service will not start without one. The `uploads` folder (ID photos, CORs, profile pictures) is also lost on every redeploy unless you attach persistent storage.

## Demo Credentials & Seeding

> **Note on Data Seeding & Scraping:** 
> There are only **4 sample students** (all BSIT 3-E) seeded in the database, which represent the developers of this project. Their subjects follow the real BSIT curriculum and their grades are randomly generated. You can use their credentials as examples for creating an account. Generating accounts using real student IDs isn't possible yet because we do not currently have an implemented ETL pipeline to the university's central system.
> 
> **Apify Scraping Service:** The Facebook posts scraper is currently **enabled** (`SCRAPER_ENABLED = true` in [`backend/src/main/java/com/iuep/service/ScraperService.java`](backend/src/main/java/com/iuep/service/ScraperService.java)). It also needs an `APIFY_TOKEN` (put it in a git-ignored `.env` file next to `start.bat`). The first scrape of each page seeds the latest 5 posts; after that it only fetches posts newer than the newest one stored (checked daily, failures retried after 15 minutes). Set the flag back to `false` to save Apify credits.

### Seeded Student Accounts
The following students are pre-loaded in the database. You can use their Student ID and birthday to simulate a full signup flow on the live site. You can use any email address that you have access to receive OTP codes.

> **How to simulate a signup:**
> 1. Go to the **Sign Up** page and enter a student's **Student ID** from the table below.
> 2. The system will verify the ID exists, then ask for the student's **birthday** as identity confirmation.
> 3. After passing verification, enter an **email address** to receive an OTP.
> 4. Complete the OTP verification and set a new username and password.

The server enforces this order: a correct birthday starts a 30-minute signup, and an account is only created after the code mailed to that same email address has been confirmed. Five wrong birthdays lock a student ID's signup for 24 hours, a code stops working after five wrong guesses, and one email address can be sent five codes per 15 minutes. Signups in progress and the birthday counts are kept in memory, so restarting the server clears them.

**Forgot Password** is enforced the same way: entering the code mailed to the account gives the browser a single-use token, valid for 10 minutes, and the server only sets a new password for that student when the token comes with the request.

| Student ID | Full Name | Birthday |
| :--- | :--- | :--- |
| `240475` | Jules Ian Cajandab Tomacas | June 8, 2006 |
| `235828` | Kent Jeanne Saradogan De Leon | November 21, 2000 |
| `244556` | Keniel Drew Dimaculangan De Asis | December 20, 2005 |
| `244530` | Jovan Pabia Atencio | February 5, 2006 |

### Admin Access
For administrative access, sample credentials have been pre-configured:
- **Username:** `admin`
- **Password:** `admin123`

*These credentials can be configured later in the dashboard and are provided solely for demo purposes.*
