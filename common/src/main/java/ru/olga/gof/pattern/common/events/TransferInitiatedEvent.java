package ru.olga.gof.pattern.common.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Событие: перевод инициирован.
 * Публикуется Account Service после дебетования счёта-источника.
 *
 * ХОРЕОГРАФИЯ: Account Service не знает кто слушает это событие.
 * Payment Service и Notification Service подписываются на него независимо.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferInitiatedEvent {

    /** Уникальный идентификатор перевода — ключ идемпотентности во всех сервисах. */
    private String transferId;
    private String customerId;
    /** Счёт-источник (уже задебетован на момент публикации события) */
    private String fromAccountId;
    private String toAccountId;
    private BigDecimal amount;
    private String currency;
    private Instant timestamp;
}
