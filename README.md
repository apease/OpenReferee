# OpenReferee

A free, web-based application for managing paper submission, peer review and acceptance for scientific journals and conferences.

**Status:** phases 1 to 4 of [PLAN.md](PLAN.md), the first usable release, are built: foundation
(project setup, database, login, roles and audit log), submission (venue settings, paper form,
PDF uploads with virus scanning, and versions), review (invitations, conflicts of interest, review
forms and deadlines) and decisions (revision rounds, decision letters and notifications). Phases 5
(conference tools: tracks, bulk assignment and batch release) and 6 (launch readiness: admin
reports, accessibility, security testing, backups and deployment) are built too. See
[docs/operations.md](docs/operations.md) for deploying, backing up, monitoring and the security and
accessibility review results.

## Layout

| Path | Contents |
|---|---|
| `backend/` | Spring Boot application (Java 21, Maven), REST API under `/api` |
| `backend/src/main/resources/db/migration/` | Flyway migrations for PostgreSQL |
| `api/openapi.json` | The API spec, written by `OpenApiSpecTest`; the frontend's client is generated from it |
| `frontend/` | React and TypeScript client (Vite) |
| `docker-compose.yml` | PostgreSQL, S3-compatible storage (SeaweedFS), ClamAV and Mailpit for local development |
| `Dockerfile` | The production image: frontend and backend in one Spring Boot application |
| `deploy/` | Production Compose file, Caddy configuration and an example `.env` |
| `scripts/` | Database backup and restore |
| `docs/operations.md` | Deployment, backups, monitoring, security and accessibility |
| `.github/` | CI (tests, build, spec checks, image build) and Dependabot |

## Running locally

Requirements: JDK 21 or later, Maven, Node.js 20 or later, and Docker.

Start PostgreSQL, object storage and the virus scanner, either with Compose:

```bash
docker compose up -d
```

or with plain Docker:

```bash
docker run -d --name openreferee-db -e POSTGRES_DB=openreferee -e POSTGRES_USER=openreferee -e POSTGRES_PASSWORD=openreferee -p 5432:5432 -v openreferee-pgdata:/var/lib/postgresql postgres:18
```

```bash
docker run -d --name openreferee-s3 -p 8333:8333 -v openreferee-s3data:/data chrislusf/seaweedfs:latest server -s3 -dir=/data
```

```bash
docker run -d --name openreferee-clamav -e CLAMD_CONF_StreamMaxLength=60M -p 3310:3310 -v openreferee-clamdb:/var/lib/clamav clamav/clamav:stable
```

```bash
docker run -d --name openreferee-mail -p 1025:1025 -p 8025:8025 axllent/mailpit:latest
```

ClamAV downloads its signatures on first start and accepts connections a minute or two later.
Mail sent in development can be read at http://localhost:8025.

Start the backend on port 8080. The `dev` profile creates the administrator account in
`backend/src/main/resources/application-dev.yml` on first start:

```bash
cd backend && SPRING_PROFILES_ACTIVE=dev mvn spring-boot:run
```

Start the frontend on port 5173; it proxies `/api` to the backend:

```bash
cd frontend && npm install && npm run dev
```

Outside development, create the first administrator by setting `OPENREFEREE_ADMIN_EMAIL` and
`OPENREFEREE_ADMIN_PASSWORD`. Other settings:

| Variable | Default | Meaning |
|---|---|---|
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | local `openreferee` database | PostgreSQL connection |
| `S3_ENDPOINT` | `http://localhost:8333` | Any S3-compatible store; leave empty for AWS S3 |
| `S3_REGION`, `S3_BUCKET` | `us-east-1`, `openreferee` | Bucket location and name |
| `S3_ACCESS_KEY`, `S3_SECRET_KEY` | `openreferee` | Storage credentials |
| `S3_CREATE_BUCKET` | `false` (`true` in `dev`) | Create the bucket on start-up if missing |
| `CLAMD_HOST`, `CLAMD_PORT` | `localhost`, `3310` | The clamd virus scanner |
| `MAIL_HOST`, `MAIL_PORT` | `localhost`, `1025` | SMTP server for notifications |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | empty | SMTP credentials, if needed |
| `MAIL_FROM` | `OpenReferee <no-reply@openreferee.local>` | Sender address |
| `OPENREFEREE_PUBLIC_URL` | `http://localhost:5173` | Base of links in emails, including any base path |
| `OPENREFEREE_UPLOAD_TMP` | `$TMPDIR/openreferee-uploads` | The only directory uploads in progress are written to; created owner-only |
| `OPENREFEREE_BASE_PATH` | empty | Serve under a path such as `/openreferee`; also needed when building the frontend (see [operations](docs/operations.md#serving-under-a-path)) |

clamd's `StreamMaxLength` must be at least the 50 MB upload limit. If clamd cannot be reached,
uploads are refused rather than stored unscanned, and downloads are refused rather than served
unscanned. The `prod` profile will not start with virus scanning disabled.

## Tests

```bash
cd backend && mvn test
```

The tests start their own PostgreSQL and S3 store (Adobe S3Mock) with Testcontainers, so Docker
must be running. They replace the virus scanner and the mail server with stand-ins; the clamd
client itself is tested against a fake clamd socket. `FullWorkflowIntegrationTest` is the first
release's key test: one paper goes from submission through a revision to acceptance, with each
role checked against what it must not see at every stage. They also
rewrite `api/openapi.json`; after an API change, regenerate the frontend types and commit both:

```bash
cd frontend && npm run gen:api && npm run build
```

## Security model

- Sign-in is by email and password, with a session cookie. State-changing requests must echo
  the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header; the generated client does this.
- Registering emails a confirmation link; the account is created only when the link is used
  with the password chosen at registration. Registration and password-reset requests answer the
  same whether or not an account exists.
- Three failed sign-ins in a row lock an account, and the administrators are emailed. The owner
  reopens it by setting a new password from an emailed reset link, which an administrator then
  approves. A locked account answers like a wrong password. See
  [operations](docs/operations.md#locked-accounts).
- Administrator is a system-wide flag. Editor, reviewer and author (`SUBMITTER` in the API) are roles held per venue.
- Every request reloads the user from the database, so disabling an account or removing a role
  takes effect immediately. All access checks go through `AccessService`.
- The audit log is append-only: the database rejects updates, deletes and truncation. An
  administrator acting without the venue role a task needs is let through and logged as an
  override.

## Viewing as another role

- An administrator can see the site as an editor, reviewer or author of one venue would, from
  the "View as" menu in the top bar. A coloured frame surrounds the window and a banner names the
  role, with a button to exit back to the administrator view.
- The server enforces the choice, not just the pages: while it lasts the administrator has that one
  role in that venue and no administrator powers, so what they see is what a real holder of the
  role may reach. It lasts for the session, and ends if the account stops being an administrator.
- Starting and stopping are audited (`VIEW_AS_STARTED`, `VIEW_AS_ENDED`), and anything done in the
  mode is logged with a `viewingAs` note, so it is told apart from the work of a real role holder.
- It is a role, not another person: the administrator sees their own reviews and submissions, so
  pages that list a reviewer's assignments or an author's papers will usually be empty.

## Venue images

- Editors and administrators can give a venue an image, such as its logo, from the venue's
  settings page. It appears beside the venue's name in page headings, on the "Submit a paper"
  cards, and in venue lists.
- Uploads may be PNG, JPEG or GIF, up to 5 MB. The server decodes the image and stores it again as
  a PNG no larger than 600 pixels on its longest side, which drops metadata and anything else
  hidden in the file. SVG is not accepted, since it can carry scripts.
- Pages scale the image down to fit each place it appears while keeping its shape, so any aspect
  ratio works; wide logos on a plain or transparent background look best.

## Submissions

- A paper is drafted, given its PDF, then submitted. Submitting fixes that version for good: the
  database refuses to replace its file or delete it. A revision (phase 4) is a new version.
- Uploads must be PDFs of at most 50 MB, pass the ClamAV scan and contain no active content
  (JavaScript, launch actions, attached files and the like). A file that fails is quarantined,
  and the paper's editors are emailed who uploaded it, when, from which address, and its SHA-256.
  Stored files are scanned again before every download. See
  [operations](docs/operations.md#uploads-and-quarantine).
- Drafts are private to the submitter. Editors see a venue's papers once submitted, except papers
  they submitted or are listed as an author of; that conflict of interest bars administrators too.
- Downloads go through the API, which checks access each time and serves the file under a neutral
  name, since the uploaded file name may identify the authors.
- Each venue chooses double-blind (the default), single-blind or open review. For double-blind
  venues, authors are reminded to remove identifying details from the PDF itself.

## Final versions

- Once an acceptance is released, the submitter uploads the final PDF and the LaTeX sources as
  one .zip or .tar.gz archive, then submits them; the editors are notified. Both files are
  required, and both are rescanned when the final version is submitted. Submitted final versions
  cannot be changed.
- Archives may hold only LaTeX sources, bibliographies and figures (no hidden files, programs,
  links or nested archives), up to 50 MB packed and 500 MB unpacked. Every entry is scanned and
  checked, in memory; nothing is unpacked to disk, and **the server never compiles LaTeX**.

## Review

- An editor sends a submitted or screened paper to review, which opens a round for its current
  version. Only one round is open at a time. The round keeps a copy of the venue's review form, so
  editing the form later affects only rounds opened afterwards.
- Editors invite registered users, who are given the reviewer role in the venue. The deadline
  defaults to the venue's review period and can be changed until the review is in. Invitations
  past their deadline are flagged as overdue.
- Reviewers see the title and abstract to decide, and the PDF once they accept. Under double-blind
  review the authors are withheld from them, in the API as well as the page.
- A review scores each question on the venue's form and gives a recommendation, comments to the
  author and confidential comments to the editor. Drafts are private to the reviewer; a submitted
  review is final, which the database enforces. Authors see no reviews or reviewer names until a
  decision is released (phase 4).
- Conflicts of interest: the submitter and listed authors are always conflicted. Submitters can
  name others, reviewers can declare a conflict when declining, and editors can record one. Nobody
  conflicted can be invited to review or handle the paper as an editor. Submitters see only the
  conflicts they named, so reviewers' declarations do not reveal who was invited.

## Decisions and notifications

- When the reviews are in, the editor closes the round, which cancels invitations still
  outstanding, and the paper awaits a decision: accept, minor or major revision, or reject. Before
  review, a paper can only be rejected.
- The editor starts from a drafted letter and edits it. At journals, sending the decision releases
  it at once; venues that hold decisions (conferences, by default) keep it until released, as
  below. A released decision is final, which the database enforces.
- Authors see the letter with each review's comments to the author, labelled "Reviewer 1",
  "Reviewer 2" and so on. Reviewers are named only at venues with open review. Scores and
  confidential comments are never shown to authors.
- A revision decision opens a new version for the authors, who revise the details, write a
  response to the reviewers, upload the revised PDF and submit. Earlier versions, decisions and
  reviews are kept. The editor then sends the revision to a new round, and returning reviewers see
  the authors' response.
- Notifications go to the in-app inbox and by email: submissions and revisions received,
  invitations and responses, reviews submitted, deadline changes, reminders three days before a
  deadline, overdue notices, and decisions. Corresponding authors without accounts get the
  decision by email.
- Email is queued in the database in the same transaction as the action it reports, then sent by a
  background job that retries failures with growing delays (up to six hours apart) and gives up
  after ten attempts. A mail outage delays notifications but never loses them.

## Conference tools

- **Tracks.** A conference can have tracks, each with an optional submission deadline. When a
  venue has tracks, authors must choose one. After a track's deadline, new papers cannot be
  created in it or submitted to it; drafts can still be edited, and editors can move papers
  between tracks. Editors filter the venue's papers by track.
- **Bulk assignment.** Editors assign reviewers to many papers at once, from the venue's reviewers
  or a list of emails, with a target number per paper. Papers with the fewest eligible reviewers are
  staffed first, and each place goes to the eligible reviewer with the fewest open requests in the
  venue. Conflicted reviewers, and anyone already asked in the paper's round, are never chosen. The
  plan is previewed first; applying it sends papers to review where needed and invites everyone.
  Running it again tops papers up to the target, and unfilled places are reported.
- **Batch release.** Venues can hold decisions (conferences do by default). A held decision is
  invisible to the authors, can still be edited, and is released with the others from the venue's
  page, for the whole venue or one track. Authors are notified only on release. Papers the
  releasing editor is conflicted with are skipped and counted.

## License

OpenReferee is licensed under the [Apache License, Version 2.0](LICENSE).
