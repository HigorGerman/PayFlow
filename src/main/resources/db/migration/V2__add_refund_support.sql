ALTER TABLE transfers ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'TRANSFER';
ALTER TABLE transfers ADD COLUMN refunded BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE transfers ADD COLUMN refunded_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE transfers ADD COLUMN original_transfer_id UUID;

ALTER TABLE transfers ADD CONSTRAINT ck_transfers_type CHECK (type IN ('TRANSFER', 'REFUND'));
ALTER TABLE transfers ADD CONSTRAINT fk_transfers_original FOREIGN KEY (original_transfer_id) REFERENCES transfers (id);
ALTER TABLE transfers ADD CONSTRAINT uk_transfers_original_transfer_id UNIQUE (original_transfer_id);

CREATE INDEX idx_transfers_original_transfer_id ON transfers (original_transfer_id);
