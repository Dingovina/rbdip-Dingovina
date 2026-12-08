-- Lab 3 (expand-contract), backfill step: split full_name into
-- first_name/last_name for every existing customer.
-- Split convention: the first word goes to first_name, everything after
-- the first space goes to last_name; single-word names keep NULL
-- last_name (the column stays nullable). The app reconstructs the
-- display name as first_name + ' ' + last_name, so the split round-trips.

UPDATE customers SET
    first_name = substring(full_name FROM 1 FOR position(' ' IN full_name) - 1),
    last_name = substring(full_name FROM position(' ' IN full_name) + 1)
WHERE full_name IS NOT NULL AND position(' ' IN full_name) > 0;

UPDATE customers SET first_name = full_name
WHERE full_name IS NOT NULL AND position(' ' IN full_name) = 0;

ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;
