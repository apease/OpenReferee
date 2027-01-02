-- A final version is submitted with both its PDF and its LaTeX source archive. Rows submitted
-- before this rule are left as they are.
alter table final_version
    add constraint final_version_submitted_complete
        check (submitted_at is null or (file_key is not null and source_key is not null)) not valid;
