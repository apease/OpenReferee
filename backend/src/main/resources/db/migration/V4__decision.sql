alter table paper_version
    add column response_to_reviewers text not null default '';

alter table review_assignment
    add column reminder_sent_at       timestamptz,
    add column overdue_notice_sent_at timestamptz;

-- An editor's decision on one version of a paper, with the letter sent to the authors. A desk
-- rejection has no review round. Authors see a decision and its reviews only once released.
create table decision (
    id            bigint generated always as identity primary key,
    submission_id bigint      not null references submission (id),
    round_id      bigint references review_round (id),
    version_no    integer     not null,
    outcome       varchar(20) not null check (outcome in ('ACCEPT', 'MINOR_REVISION', 'MAJOR_REVISION', 'REJECT')),
    letter        text        not null,
    decided_by    bigint      not null references app_user (id),
    decided_at    timestamptz not null default now(),
    released_at   timestamptz
);

create index decision_submission on decision (submission_id, decided_at);

-- A released decision is what the authors were told: it cannot be changed or removed.
create function decision_released_final() returns trigger
    language plpgsql as
$$
begin
    if old.released_at is not null then
        raise exception 'released decisions cannot be changed';
    end if;
    return case when tg_op = 'DELETE' then old else new end;
end;
$$;

create trigger decision_released_final
    before update or delete on decision
    for each row execute function decision_released_final();

-- Notifications are both the in-app inbox (rows with a user) and the outgoing mail queue. Writing
-- them in the same transaction as the action they report means a mail failure never loses one.
create table notification (
    id              bigint generated always as identity primary key,
    user_id         bigint references app_user (id),
    to_email        varchar(320)  not null,
    kind            varchar(40)   not null,
    subject         varchar(300)  not null,
    body            text          not null,
    link            varchar(500),
    created_at      timestamptz   not null default now(),
    read_at         timestamptz,
    sent_at         timestamptz,
    attempts        integer       not null default 0,
    next_attempt_at timestamptz   not null default now(),
    last_error      varchar(1000),
    failed_at       timestamptz
);

create index notification_outbox on notification (next_attempt_at) where sent_at is null and failed_at is null;
create index notification_inbox on notification (user_id, created_at desc);
