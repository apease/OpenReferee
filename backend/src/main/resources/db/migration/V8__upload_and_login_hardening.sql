-- Account lockout: three failed sign-ins in a row lock the account. The owner sets a new
-- password through an emailed link, and an administrator then approves it.
alter table app_user
    add column failed_logins       integer     not null default 0,
    add column locked_at           timestamptz,
    add column unlock_requested_at timestamptz;

-- Single-use links sent by email. Only a SHA-256 hash of each token is kept. A registration
-- link carries the pending account, which is created only when the link is used, together with
-- the password chosen at registration.
create table email_token (
    id            bigint generated always as identity primary key,
    purpose       varchar(20)  not null check (purpose in ('REGISTRATION', 'PASSWORD_RESET')),
    email         varchar(320) not null check (email = lower(email)),
    user_id       bigint references app_user (id) on delete cascade,
    display_name  varchar(200),
    password_hash varchar(200),
    token_hash    varchar(64)  not null unique,
    created_at    timestamptz  not null default now(),
    expires_at    timestamptz  not null,
    used_at       timestamptz
);

create index email_token_email on email_token (email, created_at desc);

-- Uploads the checks found suspicious. The file itself is kept under the storage area's
-- quarantine/ prefix, never under the prefixes that downloads read from. Rows are evidence and are
-- never changed or removed; the submission may be deleted later, so it is not a foreign key.
create table quarantined_file (
    id             bigint generated always as identity primary key,
    submission_id  bigint,
    venue_id       bigint       not null references venue (id),
    uploader_id    bigint       references app_user (id),
    uploader_email varchar(320),
    ip_address     varchar(64),
    file_kind      varchar(20)  not null check (file_kind in ('PAPER', 'FINAL_PAPER', 'SOURCE')),
    file_name      varchar(255) not null,
    file_size      bigint       not null,
    file_sha256    varchar(64)  not null,
    reason         varchar(1000) not null,
    storage_key    varchar(500) not null,
    original_key   varchar(500),
    quarantined_at timestamptz  not null default now()
);

create index quarantined_file_original on quarantined_file (original_key) where original_key is not null;

create trigger quarantined_file_no_update_or_delete
    before update or delete on quarantined_file
    for each row execute function audit_event_append_only();

-- The final version of an accepted paper: its PDF and, optionally, a LaTeX source archive. Once
-- submitted, its files are fixed for good.
create table final_version (
    submission_id  bigint primary key references submission (id) on delete cascade,
    file_key       varchar(500),
    file_name      varchar(255),
    file_size      bigint,
    file_sha256    varchar(64),
    source_key     varchar(500),
    source_name    varchar(255),
    source_size    bigint,
    source_sha256  varchar(64),
    source_files   integer,
    created_at     timestamptz not null default now(),
    submitted_at   timestamptz
);

create function final_version_frozen() returns trigger
    language plpgsql as
$$
begin
    if tg_op = 'DELETE' then
        if old.submitted_at is not null then
            raise exception 'submitted final versions cannot be deleted';
        end if;
        return old;
    end if;
    if old.submitted_at is not null and (
            new.submitted_at is distinct from old.submitted_at
            or new.file_key is distinct from old.file_key
            or new.file_sha256 is distinct from old.file_sha256
            or new.source_key is distinct from old.source_key
            or new.source_sha256 is distinct from old.source_sha256) then
        raise exception 'submitted final versions cannot be changed';
    end if;
    return new;
end;
$$;

create trigger final_version_frozen
    before update or delete on final_version
    for each row execute function final_version_frozen();
