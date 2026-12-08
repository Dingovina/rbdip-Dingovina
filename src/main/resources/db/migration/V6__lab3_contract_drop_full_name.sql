-- Lab 3 (expand-contract), contract step: all readers and writers now
-- use first_name/last_name, so the old full_name column can be dropped.
ALTER TABLE customers DROP COLUMN full_name;
