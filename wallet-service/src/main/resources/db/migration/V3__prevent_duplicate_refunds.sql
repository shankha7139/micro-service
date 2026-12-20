CREATE UNIQUE INDEX uk_wallet_refund_reference
    ON wallet_transactions (wallet_id, reference_id)
    WHERE transaction_type = 'REFUND';