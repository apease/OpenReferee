create table app_user (
    id            bigint generated always as identity primary key,
    email         varchar(320) not null unique check (email = lower(email)),
    display_name  varchar(200) not null,
    password_hash varchar(200) not null,
    system_admin  boolean      not null default false,
    enabled       boolean      not null default true,
    created_at    timestamptz  not null default now()
);

create table venue (
    id         bigint generated always as identity primary key,
    slug       varchar(64)  not null unique check (slug ~ '^[a-z0-9][a-z0-9-]{1,63}$'),
    name       varchar(300) not null,
    kind       varchar(20)  not null check (kind in ('JOURNAL', 'CONFERENCE')),
    created_at timestamptz  not null default now()
);

create table role_assignment (
    id         bigint generated always as identity primary key,
    user_id    bigint      not null references app_user (id),
    venue_id   bigint      not null references venue (id),
    role       varchar(20) not null check (role in ('EDITOR', 'REVIEWER', 'SUBMITTER')),
    granted_at timestamptz not null default now(),
    granted_by bigint references app_user (id),
    unique (user_id, venue_id, role)
);

create index role_assignment_venue on role_assignment (venue_id);

create table audit_event (
    id             bigint generated always as identity primary key,
    occurred_at    timestamptz  not null default now(),
    actor_id       bigint references app_user (id),
    actor_email    varchar(320),
    action         varchar(64)  not null,
    venue_id       bigint references venue (id),
    target_type    varchar(64),
    target_id      bigint,
    admin_override boolean      not null default false,
    details        jsonb        not null default '{}'::jsonb,
    ip_address     varchar(64)
);

create index audit_event_occurred on audit_event (occurred_at desc);
create index audit_event_venue on audit_event (venue_id, occurred_at desc);
create index audit_event_actor on audit_event (actor_id, occurred_at desc);

-- The audit log is append-only: rows can never be changed or removed.
create function audit_event_append_only() returns trigger
    language plpgsql as
$$
begin
    raise exception 'audit_event is append-only';
end;
$$;

create trigger audit_event_no_update_or_delete
    before update or delete on audit_event
    for each row execute function audit_event_append_only();

create trigger audit_event_no_truncate
    before truncate on audit_event
    for each statement execute function audit_event_append_only();
