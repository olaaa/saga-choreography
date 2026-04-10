package ru.olga.gof.pattern.common.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Событие: средства возвращены на счёт-источник.
 * Публикуется Account Service после компенсирующего кредита.
 *
 * Слушает: Notification Service ("Средства возвращены").
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferCompensatedEvent {

    private String transferId;
    private String customerId;
    private String fromAccountId;
    private BigDecimal amount;
    private String currency;
    private String reason;
    private Instant timestamp;
}
