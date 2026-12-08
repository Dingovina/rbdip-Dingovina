-- Lab 3 (expand-contract), expand step: add first_name/last_name next to
-- full_name and relax the NOT NULL on full_name, so writers may stop
-- filling it before the contract step removes the column entirely.
-- Existing readers of full_name keep working throughout.

ALTER TABLE customers ADD COLUMN first_name VARCHAR(255);
ALTER TABLE customers ADD COLUMN last_name VARCHAR(255);

ALTER TABLE customers ALTER COLUMN full_name DROP NOT NULL;
