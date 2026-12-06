--liquibase formatted sql

--changeset demo:004-housekeeping-indexes
-- The nightly purge deletes by age. Without these it scans the whole table, which is exactly the table
-- that grows. (Partial: unpublished rows are never purged, so they do not belong in the index.)
CREATE INDEX idx_outbox_message_published ON outbox_message (published_at) WHERE published_at IS NOT NULL;
CREATE INDEX idx_processed_message_processed_at ON processed_message (processed_at);
