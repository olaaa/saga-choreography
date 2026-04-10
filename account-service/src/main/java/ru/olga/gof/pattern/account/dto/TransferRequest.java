package ru.olga.gof.pattern.account.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferRequest {
    private String customerId;
    private String fromAccountId;
    private String toAccountId;
    private BigDecimal amount;
    private String currency;
}
