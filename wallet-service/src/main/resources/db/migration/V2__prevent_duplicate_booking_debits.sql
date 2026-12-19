CREATE UNIQUE INDEX uk_wallet_debit_reference
    ON wallet_transactions (wallet_id, reference_id)
    WHERE transaction_type = 'DEBIT';