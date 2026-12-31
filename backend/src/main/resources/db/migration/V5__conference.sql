-- Conference tracks, each with its own submission deadline.
create table track (
    id                  bigint generated always as identity primary key,
    venue_id            bigint       not null references venue (id),
    name                varchar(200) not null,
    description         text         not null default '',
    submission_deadline timestamptz,
    created_at          timestamptz  not null default now(),
    unique (venue_id, name)
);

alter table submission
    add column track_id bigint references track (id);

create index submission_track on submission (track_id);

-- Venues that hold decisions until an editor releases them together. Conferences do by default.
alter table venue
    add column hold_decisions boolean not null default false;

update venue set hold_decisions = true where kind = 'CONFERENCE';

-- At most one decision per paper can be awaiting release.
create unique index decision_one_pending on decision (submission_id) where released_at is null;
