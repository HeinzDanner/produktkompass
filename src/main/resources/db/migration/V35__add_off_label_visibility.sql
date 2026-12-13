ALTER TABLE off_labels ADD COLUMN visibility VARCHAR(10) DEFAULT 'AUTO' NOT NULL;

ALTER TABLE off_labels ADD CONSTRAINT ck_off_labels_visibility
    CHECK (visibility IN ('AUTO', 'SHOW', 'HIDE'));
