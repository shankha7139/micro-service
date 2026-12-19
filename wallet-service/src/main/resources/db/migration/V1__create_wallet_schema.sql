CREATE TABLE wallets (
                         id UUID PRIMARY KEY,
                         user_id UUID NOT NULL,
                         balance NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
                         currency VARCHAR(3) NOT NULL DEFAULT 'INR',
                         created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                         updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                         CONSTRAINT uk_wallet_user UNIQUE (user_id),
                         CONSTRAINT chk_wallet_balance CHECK (balance >= 0)
);

CREATE TABLE wallet_transactions (
                                     id UUID PRIMARY KEY,
                                     wallet_id UUID NOT NULL,
                                     transaction_type VARCHAR(20) NOT NULL,
                                     amount NUMERIC(19, 2) NOT NULL,
                                     balance_before NUMERIC(19, 2) NOT NULL,
                                     balance_after NUMERIC(19, 2) NOT NULL,
                                     reference_id UUID NOT NULL,
                                     idempotency_key VARCHAR(100) NOT NULL,
                                     created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                     CONSTRAINT fk_transaction_wallet
                                         FOREIGN KEY (wallet_id) REFERENCES wallets(id),

                                     CONSTRAINT chk_transaction_type
                                         CHECK (transaction_type IN ('CREDIT', 'DEBIT', 'REFUND')),

                                     CONSTRAINT chk_transaction_amount
                                         CHECK (amount > 0),

                                     CONSTRAINT chk_transaction_balances
                                         CHECK (balance_before >= 0 AND balance_after >= 0),

                                     CONSTRAINT chk_transaction_calculation
                                         CHECK (
                                             (transaction_type = 'DEBIT'
                                                 AND balance_after = balance_before - amount)
                                                 OR
                                             (transaction_type IN ('CREDIT', 'REFUND')
                                                 AND balance_after = balance_before + amount)
                                             ),

                                     CONSTRAINT uk_wallet_idempotency
                                         UNIQUE (wallet_id, idempotency_key)
);

CREATE INDEX idx_transaction_wallet_created
    ON wallet_transactions(wallet_id, created_at DESC);

CREATE INDEX idx_transaction_reference
    ON wallet_transactions(reference_id);