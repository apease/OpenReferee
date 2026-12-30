alter table venue
    add column review_days     integer not null default 21 check (review_days between 1 and 365),
    add column review_criteria jsonb   not null default '[
        {"key": "originality", "label": "Originality", "description": "How new are the ideas and results?", "min": 1, "max": 5},
        {"key": "soundness", "label": "Technical soundness", "description": "Are the methods and claims correct and well supported?", "min": 1, "max": 5},
        {"key": "clarity", "label": "Clarity", "description": "Is the paper clearly written and organised?", "min": 1, "max": 5},
        {"key": "relevance", "label": "Relevance", "description": "How well does the paper fit this venue?", "min": 1, "max": 5}
    ]'::jsonb;

-- People who must not handle or review a submission, named by email so that authors can list
-- people without accounts. The submitter and listed authors are always conflicted as well.
create table conflict (
    id            bigint generated always as identity primary key,
    submission_id bigint        not null references submission (id) on delete cascade,
    email         varchar(320)  not null check (email = lower(email)),
    source        varchar(20)   not null check (source in ('AUTHOR', 'REVIEWER', 'EDITOR')),
    reason        varchar(1000) not null default '',
    created_by    bigint references app_user (id),
    created_at    timestamptz   not null default now(),
    unique (submission_id, email)
);

-- One round of review of one paper version. The review form is copied from the venue when the
-- round opens, so later changes to the venue's form do not affect reviews already under way.
create table review_round (
    id            bigint generated always as identity primary key,
    submission_id bigint      not null references submission (id),
    round_no      integer     not null,
    version_no    integer     not null,
    criteria      jsonb       not null,
    created_at    timestamptz not null default now(),
    closed_at     timestamptz,
    unique (submission_id, round_no)
);

create unique index review_round_one_open on review_round (submission_id) where closed_at is null;

create table review_assignment (
    id             bigint generated always as identity primary key,
    round_id       bigint      not null references review_round (id),
    reviewer_id    bigint      not null references app_user (id),
    status         varchar(20) not null check (status in ('INVITED', 'ACCEPTED', 'DECLINED', 'SUBMITTED', 'CANCELLED')),
    invited_by     bigint references app_user (id),
    invited_at     timestamptz not null default now(),
    responded_at   timestamptz,
    due_at         timestamptz not null,
    decline_reason varchar(2000),
    unique (round_id, reviewer_id)
);

create index review_assignment_reviewer on review_assignment (reviewer_id, status);

create table review (
    id                    bigint generated always as identity primary key,
    assignment_id         bigint      not null unique references review_assignment (id),
    scores                jsonb       not null default '{}'::jsonb,
    recommendation        varchar(20) check (recommendation in ('ACCEPT', 'MINOR_REVISION', 'MAJOR_REVISION', 'REJECT')),
    comments_to_author    text        not null default '',
    confidential_comments text        not null default '',
    updated_at            timestamptz not null default now(),
    submitted_at          timestamptz
);

-- A submitted review is final and cannot be changed or removed.
create function review_submitted_final() returns trigger
    language plpgsql as
$$
begin
    if old.submitted_at is not null then
        raise exception 'submitted reviews cannot be changed';
    end if;
    return case when tg_op = 'DELETE' then old else new end;
end;
$$;

create trigger review_submitted_final
    before update or delete on review
    for each row execute function review_submitted_final();
