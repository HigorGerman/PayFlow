CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    wallet_id UUID NOT NULL,
    user_id UUID NOT NULL,
    entry_type VARCHAR(20) NOT NULL,
    operation_type VARCHAR(30) NOT NULL,
    amount NUMERIC(19, 2) NOT NULL,
    balance_after NUMERIC(19, 2) NOT NULL,
    reference_id UUID,
    counterparty_name VARCHAR(150),
    description VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_ledger_wallet FOREIGN KEY (wallet_id) REFERENCES wallets (id),
    CONSTRAINT fk_ledger_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_ledger_entry_type CHECK (entry_type IN ('CREDIT', 'DEBIT')),
    CONSTRAINT ck_ledger_operation_type CHECK (operation_type IN ('INITIAL_BALANCE', 'DEPOSIT', 'TRANSFER', 'REFUND')),
    CONSTRAINT ck_ledger_amount_positive CHECK (amount > 0.00),
    CONSTRAINT ck_ledger_balance_non_negative CHECK (balance_after >= 0.00)
);

CREATE INDEX idx_ledger_user_created_at ON ledger_entries (user_id, created_at DESC);
CREATE INDEX idx_ledger_reference_id ON ledger_entries (reference_id);
