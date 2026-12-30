# OpenReferee: implementation plan

## Architecture

- **Backend:** Java (current LTS) with Spring Boot, Spring Security and a REST API, built as one modular application
- **Database:** PostgreSQL, with Flyway for schema migrations
- **Frontend:** React and TypeScript, with an API client generated from the OpenAPI spec
- **Files:** S3-compatible storage for PDFs, with virus scanning on upload
- **Email:** queued in the database, so a mail failure never loses a notification

## Roles

Roles are assigned per journal or conference (a "venue"), so one person can be an editor in one and a submitter in another.

- **Administrator:** everything, including users, venues, settings and the audit log
- **Editor:** screens papers, assigns reviewers, edits paper details, requests revisions and records decisions
- **Reviewer:** accepts or declines invitations, and sees and evaluates only assigned papers
- **Submitter:** submits and revises their own papers, and sees released feedback and decisions

The server enforces these rules on every request. Conflict-of-interest checks stop anyone from handling their own paper, and administrator overrides are logged.

## Paper workflow

Draft → Submitted → Screening → Under review → Decision → Accepted, Rejected or Revision requested

- A revision creates a new version and review round. Earlier versions are never overwritten.
- Journals use rolling submissions. Conferences add tracks, deadlines and batch decision release.

## Core data

- User, Venue, Role assignment, Track
- Submission, Author, Paper version
- Review round, Review assignment, Review, Decision
- Notification, Audit event

Reviews hold scores, a recommendation, comments to the author and confidential comments to the editor.

## Build order

1. **Foundation:** project setup, database, login, roles and audit log
2. **Submission:** venues, paper form, uploads and versions
3. **Review:** invitations, conflicts, review forms and deadlines
4. **Decisions:** revision rounds, decision letters and notifications
5. **Conference tools:** tracks, bulk assignment and batch release
6. **Launch readiness:** admin reports, accessibility, security testing, backups and deployment

Phases 1–4 make a usable first release. Its key test is one paper going from submission through revision to acceptance, plus checks that each role is blocked from what it shouldn't see.

## Defaults to confirm

- **Anonymity:** double-blind, configurable per venue. Authors must still remove their names from the PDF itself.
- **Login:** email and password first, with ORCID or university sign-in later
- **Out of scope:** payments, plagiarism checks, public publishing and conference registration
