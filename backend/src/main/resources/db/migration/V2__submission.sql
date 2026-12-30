alter table venue
    add column description       text        not null default '',
    add column anonymity         varchar(20) not null default 'DOUBLE_BLIND'
        check (anonymity in ('DOUBLE_BLIND', 'SINGLE_BLIND', 'OPEN')),
    add column submissions_open  boolean     not null default false;

create table submission (
    id              bigint generated always as identity primary key,
    venue_id        bigint      not null references venue (id),
    submitter_id    bigint      not null references app_user (id),
    status          varchar(30) not null check (status in (
        'DRAFT', 'SUBMITTED', 'SCREENING', 'UNDER_REVIEW', 'DECISION',
        'ACCEPTED', 'REJECTED', 'REVISION_REQUESTED')),
    current_version integer     not null default 1,
    created_at      timestamptz not null default now(),
    submitted_at    timestamptz
);

create index submission_venue_status on submission (venue_id, status);
create index submission_submitter on submission (submitter_id);

create table paper_version (
    id            bigint generated always as identity primary key,
    submission_id bigint        not null references submission (id) on delete cascade,
    version_no    integer       not null,
    title         varchar(500)  not null,
    abstract      text          not null default '',
    keywords      varchar(1000) not null default '',
    file_key      varchar(500),
    file_name     varchar(255),
    file_size     bigint,
    file_sha256   varchar(64),
    created_at    timestamptz   not null default now(),
    submitted_at  timestamptz,
    unique (submission_id, version_no)
);

create table author (
    id            bigint generated always as identity primary key,
    submission_id bigint       not null references submission (id) on delete cascade,
    position      integer      not null,
    name          varchar(300) not null,
    email         varchar(320),
    affiliation   varchar(500) not null default '',
    corresponding boolean      not null default false,
    unique (submission_id, position) deferrable initially deferred
);

-- A submitted paper version is the record of what was reviewed: its file can never be replaced
-- and the version cannot be deleted. Editors may still correct the title, abstract and keywords.
create function paper_version_frozen() returns trigger
    language plpgsql as
$$
begin
    if tg_op = 'DELETE' then
        if old.submitted_at is not null then
            raise exception 'submitted paper versions cannot be deleted';
        end if;
        return old;
    end if;
    if old.submitted_at is not null and (
            new.submission_id <> old.submission_id
            or new.version_no <> old.version_no
            or new.submitted_at is distinct from old.submitted_at
            or new.file_key is distinct from old.file_key
            or new.file_name is distinct from old.file_name
            or new.file_size is distinct from old.file_size
            or new.file_sha256 is distinct from old.file_sha256) then
        raise exception 'submitted paper versions cannot be changed';
    end if;
    return new;
end;
$$;

create trigger paper_version_frozen
    before update or delete on paper_version
    for each row execute function paper_version_frozen();
