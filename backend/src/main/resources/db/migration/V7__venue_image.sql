-- An optional image (such as a logo) per venue, stored as a normalised PNG in object storage.
alter table venue
    add column image_key varchar(200);
