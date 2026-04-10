package ru.olga.gof.pattern.common.model;

/**
 * Статусы перевода.
 *
 * В хореографии нет центрального места где этот статус обновляется.
 * Каждый сервис ведёт свой локальный учёт обработанных transferId.
 */
public enum TransferStatus {
    INITIATED,
    EXECUTED,
    COMPENSATING,
    COMPENSATED
}
