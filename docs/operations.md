# Operating OpenReferee

This guide covers deploying, backing up, monitoring and securing a production installation. For
development setup, see the [README](../README.md).

## Deploying

OpenReferee ships as one Docker image: the React frontend is compiled into the Spring Boot
application, which serves both the pages and the API. A single server runs it with
[deploy/docker-compose.prod.yml](../deploy/docker-compose.prod.yml):

| Service | Purpose |
|---|---|
| `app` | OpenReferee, built from the repository's `Dockerfile`, running as a non-root user |
| `postgres` | The database (PostgreSQL 18), on a named volume |
| `clamav` | Virus scanning of uploads |
| `caddy` | HTTPS reverse proxy; obtains and renews the certificate automatically. Optional: started only with `--profile caddy` |

Uploaded PDFs go to an S3-compatible object store you provide (AWS S3, Cloudflare R2, Backblaze
B2, or a self-hosted SeaweedFS), and mail goes to an SMTP server you provide.

1. Point a DNS name at the server and open ports 80 and 443. (If the server already runs a web
   server, see [Behind an existing web server](#behind-an-existing-web-server) instead.)
2. Copy `deploy/.env.example` to `deploy/.env` and fill it in. It holds secrets; git ignores it.
3. Create the bucket, with versioning turned on if the provider supports it.
4. Start everything:

   ```bash
   docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env --profile caddy up -d --build
   ```

5. Sign in as the administrator from `.env`, change the password, then remove
   `OPENREFEREE_ADMIN_PASSWORD` from `.env`. It is only used when no administrator exists.

To upgrade, pull the new code and run the same command. Database migrations (Flyway) run on
start-up; take a backup first.

The `prod` profile, which the image uses by default:

- marks the session and CSRF cookies `Secure`, so the site must be served over HTTPS;
- trusts `X-Forwarded-*` headers from the reverse proxy, so client addresses (used for sign-in
  throttling and the audit log) are the real ones;
- turns off the OpenAPI document and Swagger UI;
- shuts down gracefully, finishing requests in progress.

### Behind an existing web server

When the server already serves other sites on ports 80 and 443, leave Caddy out and let that web
server pass OpenReferee's requests on. The app listens on `127.0.0.1:OPENREFEREE_APP_PORT`
(default 8080), reachable only from the server itself. Start it without the `caddy` profile:

```bash
docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env up -d --build
```

The web server must send `X-Forwarded-Proto: https` and keep the original `Host` header, and must
accept request bodies of at least 51 MB.

### Serving under a path

OpenReferee can live under a path of an existing site, such as
`https://crosstalk.nps.edu/openreferee/`, instead of having its own host name. Set
`OPENREFEREE_BASE_PATH=/openreferee` in `deploy/.env`. The path is built into the frontend, so
changing it later means rebuilding the image (`--build` does this). Links in emails pick it up
automatically.

[deploy/apache-openreferee.conf](../deploy/apache-openreferee.conf) holds the lines to add inside
the Apache site's `<VirtualHost *:443>` block. Apache passes the path through unchanged; the app's
cookies are scoped to it, so they never mix with the other site's. After adding the lines:

```bash
sudo apachectl configtest && sudo apachectl graceful
```

Sign-in sessions are stored in PostgreSQL (Spring Session), so restarting or upgrading the app does
not sign anyone out, and several app instances can share one database.

## Backing up and restoring

What to back up:

- **The database**, which holds everything except the PDFs. Use
  [scripts/backup.sh](../scripts/backup.sh) daily from cron:

  ```bash
  15 3 * * * cd /srv/openreferee && BACKUP_PG_CONTAINER=deploy-postgres-1 scripts/backup.sh >> backups/backup.log 2>&1
  ```

  It writes `backups/openreferee-<timestamp>.dump` (PostgreSQL custom format) and deletes dumps
  older than `BACKUP_KEEP_DAYS` (30). Copy the `backups` directory off the server, for example
  with `rclone` or your provider's snapshots.
- **The uploaded PDFs**, in object storage. Turn on bucket versioning or cross-region replication
  at the provider, or set `BACKUP_RCLONE_SOURCE` and `BACKUP_RCLONE_DEST` so `backup.sh` copies new
  files to a second bucket. Submitted papers are never changed or deleted by the application, so
  a copy only ever grows.
- **`deploy/.env`**, kept somewhere safe outside the server.

To restore, stop the app, create an empty database, and run
[scripts/restore.sh](../scripts/restore.sh):

```bash
docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env stop app
RESTORE_PG_CONTAINER=deploy-postgres-1 scripts/restore.sh backups/openreferee-20270101-031500.dump
docker compose -f deploy/docker-compose.prod.yml --env-file deploy/.env start app
```

The script refuses to restore into a database that already has tables. A restore was tested on
2026-12-30: a dump of a development database restored into a fresh PostgreSQL 18 container with
identical row counts in every table, the same schema version, and the audit log's append-only
rule intact. Repeat that test after major upgrades.

## Monitoring

- `GET /actuator/health` returns `{"status":"UP"}` when the app and database are working. The
  Docker image uses it as its health check. No other actuator endpoint is exposed.
- **Administration > Reports** shows each venue's workload, the number of emails waiting and
  failed, and the failed ones with their errors and a Retry button. Email that fails is retried
  with growing delays for about a day before it is marked failed, so a failed count above zero
  needs attention: usually wrong SMTP settings or a rejected address.
- **Administration > Audit log** records sign-ins (including failed ones), changes to users,
  venues and roles, every step of the review workflow, and administrator overrides.
- Logs go to standard output: `docker compose logs app`.

## Security

### Measures

- Passwords are hashed with bcrypt; at least 12 characters are required.
- New accounts are created only from an emailed link, used with the password chosen at
  registration, so nobody can claim an address they cannot read. Registration answers the same
  whether or not the address already has an account.
- Three failed sign-ins in a row lock an account (see [Locked accounts](#locked-accounts)).
  Sign-in is also refused for 15 minutes after 20 failures from one address, and registration and
  reset requests are limited per address and per email.
- Sessions are HttpOnly, SameSite=Lax cookies, `Secure` in production, and are renewed at sign-in.
- State-changing requests need a CSRF token. Its cookie is readable by the page by design (the
  page sends it back in a header); the session cookie is not.
- Every API request is checked on the server: the user is reloaded from the database, and access
  rules live in `AccessService` and `SubmissionAccess`. A test calls every API endpoint without
  signing in and expects 401, so a new endpoint cannot forget authentication.
- Conflicts of interest bar authors and declared conflicts from handling or reviewing a paper,
  administrators included.
- Responses carry a strict Content-Security-Policy (no inline scripts or styles, nothing from
  other origins), `X-Frame-Options: DENY`, `nosniff`, a referrer policy, a permissions policy, and
  cross-origin isolation headers. Caddy adds HSTS.
- Uploads are screened before they are stored, and files are rescanned before every download
  (see [Uploads and quarantine](#uploads-and-quarantine)). Downloads are checked each time and
  served with a neutral file name.
- The audit log, submitted paper versions, submitted reviews and released decisions cannot be
  changed or deleted; the database enforces this.
- CSV exports neutralise spreadsheet formulas in author-supplied text.
- Dependabot watches Maven, npm, Docker and GitHub Actions dependencies; CI fails on high-severity
  npm advisories.

### Uploads and quarantine

- **Every file is scanned.** Paper PDFs, final-version PDFs and LaTeX source archives all go to
  clamd before they are stored, and stored files are scanned again, with current signatures,
  before every download, so no PDF reaches a reviewer or editor unscanned. If clamd cannot be
  reached or errs, nothing is stored or served (the request fails with 503). The `prod` profile
  refuses to start with `openreferee.virus-scan.enabled=false`.
- **PDFs are checked for active content**: JavaScript, launch and remote-file actions, form
  submission, attached files, XFA forms and embedded media, in every object of the file. Papers
  need none of these; ordinary links are allowed. Encrypted PDFs and files that cannot be parsed
  are treated the same way, since they cannot be checked.
- **Source archives** (.zip or .tar.gz, required with every final version) are read in memory entry by entry and
  never unpacked to disk. Entry names must be plain relative paths (no `..`, absolute paths,
  drive letters or backslash tricks); only regular files and folders are allowed (no links or
  devices); only LaTeX sources, bibliographies and figures are accepted; and entry count, unpacked
  size and compression ratio are limited on the bytes actually decompressed, which stops zip
  bombs. Every entry is scanned, and PDF entries are checked for active content. **OpenReferee
  never compiles LaTeX or runs anything from an archive**; editors who build the sources should do
  so in a sandbox of their own.
- **Quarantine.** A file that fails the virus scan or the active-content check, or an archive that
  uses path tricks, links or bomb-like compression, is stored under the `quarantine/` prefix of the
  bucket, which no download reads, and recorded in the `quarantined_file` table (never changed or
  deleted). The paper's editors (or, if it has none, the administrators) are emailed the
  uploader's name and email, the time, the client address, the file's SHA-256 and the reason. A
  stored file that fails a later rescan is copied to quarantine and blocked. Inspect quarantined
  files only on an isolated machine.
- **Where files live.** Everything the application keeps goes to the object store under keys the
  server generates and checks. On the application host, uploaded bytes are written only to the
  servlet container's multipart spool, `OPENREFEREE_UPLOAD_TMP` (default
  `$TMPDIR/openreferee-uploads`), which is created readable by the application user only. The
  production Compose file mounts it, and `/tmp`, as `noexec` tmpfs and makes the container's root
  file system read-only. Keep the bucket private: no public access, no website hosting.
- clamd settings used by the Compose file: `StreamMaxLength` of at least the upload limit,
  `AlertEncrypted`, `AlertBrokenExecutables`, `HeuristicAlerts` and `PhishingScanURLs`. Keep its
  signatures updated (the image runs `freshclam`).

### Locked accounts

Three failed sign-ins in a row lock an account. A locked account answers exactly like a wrong
password, so the lock does not reveal whether an account exists. The administrators get an email
naming the account, the time and the client address, and the owner is emailed how to reopen it:

1. The owner uses **Forgot your password?** and sets a new password from the emailed link. Only the
   owner of the mailbox can do this, and it signs the account out everywhere.
2. An administrator approves it under **Administration > Users** (**Approve and unlock**). The
   owner is emailed, and can sign in with the new password.

An administrator can also set a new password for a locked account on the Users page and then
approve it. If every administrator is locked out, restart the application with
`OPENREFEREE_ADMIN_EMAIL` set to a locked administrator's address: with no unlocked administrator
left, that account is unlocked at start-up (and the event is audited). Someone repeatedly locking
an editor's account is a sign of password guessing; check the audit log for the addresses.

### Review results (2026-12-30)

The production image was scanned with OWASP ZAP 2 ways: a baseline scan (spider and passive
rules) and an active API scan driven by the OpenAPI document. Both finished with **no failures**.
Findings fixed as a result: the CSRF cookie now has `SameSite=Lax` and `Secure`; cross-origin
isolation headers were added; hashed static assets are now cacheable; and security errors on the
API return JSON rather than an HTML error page. A configuration fault was also found and fixed in
testing: Spring Session ignores `server.servlet.session.cookie`, so the session cookie is now
configured explicitly as HttpOnly and SameSite=Lax.

Remaining informational warnings, accepted:

| ZAP warning | Why it is accepted |
|---|---|
| Cookie no HttpOnly flag (`XSRF-TOKEN`) | The page must read this cookie to send the CSRF token |
| Non-storable content | HTML and API responses are deliberately not cached |
| Modern web application, session management identified | Informational |

Not yet done, and worth doing before handling sensitive venues: an authenticated active scan, a
manual penetration test, and two-factor authentication for administrators. The upload and
account changes above postdate this review.

To repeat the scans against a running instance:

```bash
docker run --rm --network host -v "$PWD/zap:/zap/wrk:rw" zaproxy/zap-stable zap-baseline.py -t http://localhost:8080 -I
```

```bash
docker run --rm --network host -v "$PWD/zap:/zap/wrk:rw" zaproxy/zap-stable zap-api-scan.py -t /zap/wrk/openapi.json -f openapi -O http://localhost:8080 -I
```

(copy `api/openapi.json` into `zap/` first).

## Accessibility

Every page was checked with axe-core 4 against WCAG 2.2 AA and axe's best-practice rules, signed
in as an administrator, an editor, a reviewer and an author: 21 pages, **no violations** after
fixes. Fixed as a result: the notifications link's accessible name now matches its visible text,
heading levels no longer skip, and action columns have header text for screen readers.

The interface also has a skip link, moves keyboard focus to the content after each navigation
(so screen readers announce the new page), keeps the page title in step with the page heading,
labels every form field, uses table headers with scope, announces errors with `role="alert"` and
confirmations with `role="status"`, and shows a visible focus outline. On narrow screens the
navigation wraps and wide tables scroll within their own box.

Not yet done: testing with screen readers (NVDA, VoiceOver) and on real phones. The automated
check of narrow layouts could not emulate a phone-sized screen in the test browser.

To repeat the axe check, run the development servers, open the app, and run in the browser
console:

```js
const s = document.createElement("script"); s.src = "/node_modules/axe-core/axe.min.js"; document.head.append(s);
// then, on each page:
(await axe.run(document, { runOnly: ["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa", "best-practice"] })).violations
```
