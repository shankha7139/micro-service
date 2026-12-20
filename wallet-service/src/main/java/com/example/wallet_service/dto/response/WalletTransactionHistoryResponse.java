package com.example.wallet_service.dto.response;

import java.util.List;

public record WalletTransactionHistoryResponse(

        List<WalletTransactionResponse> transactions,
        int pageNumber,
        int pageSize,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last

) {}
