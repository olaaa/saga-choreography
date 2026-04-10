package ru.olga.gof.pattern.account.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pulsar.client.api.*;
import org.springframework.stereotype.Service;
import ru.olga.gof.pattern.account.config.TopicConfig;
import ru.olga.gof.pattern.account.dto.TransferRequest;
import ru.olga.gof.pattern.account.dto.TransferResponse;
import ru.olga.gof.pattern.common.events.PaymentFailedEvent;
import ru.olga.gof.pattern.common.events.TransferCompensatedEvent;
import ru.olga.gof.pattern.common.events.TransferInitiatedEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Account Service — инициирование переводов и компенсация.
 *
 * ДВЕ НЕЗАВИСИМЫЕ РОЛИ В ХОРЕОГРАФИИ:
 *
 * РОЛЬ 1 — ИНИЦИАТОР:
 *   REST → дебет счёта → публикация TransferInitiatedEvent
 *   Сервис не знает что будет дальше с этим событием.
 *
 * РОЛЬ 2 — КОМПЕНСАТОР:
 *   Подписан на payment-failed → кредит счёта → публикация TransferCompensatedEvent
 *   Никто не командует "сделай возврат" — сервис реагирует на факт провала.
 *
 * ЗАЩИТА ОТ ЦИКЛИЧНОСТИ:
 *   processedTransfers — для инициирований
 *   processedCompensations — отдельный set для компенсаций
 *   Account Service НЕ подписан на transfer-initiated (свой топик).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    private final PulsarClient pulsarClient;

    // Имитация балансов (в production — БД)
    private final Map<String, BigDecimal> balances = new ConcurrentHashMap<>(Map.of(
            "ACC-001", new BigDecimal("50000.00"),
            "ACC-002", new BigDecimal("10000.00"),
            "ACC-003", new BigDecimal("1000.00")   // мало денег — для теста провала
    ));

    // Раздельные sets для идемпотентности инициирований и компенсаций
    private final Set<String> processedTransfers     = ConcurrentHashMap.newKeySet();
    private final Set<String> processedCompensations = ConcurrentHashMap.newKeySet();

    private Producer<TransferInitiatedEvent>   transferInitiatedProducer;
    private Producer<TransferCompensatedEvent> transferCompensatedProducer;
    private Consumer<PaymentFailedEvent>       paymentFailedConsumer;

    @PostConstruct
    public void init() throws PulsarClientException {
        log.info("Initializing Account Service");

        transferInitiatedProducer = pulsarClient.newProducer(Schema.JSON(TransferInitiatedEvent.class))
                .topic(TopicConfig.TRANSFER_INITIATED)
                .producerName("account-transfer-initiated-producer")
                .enableBatching(false)
                .sendTimeout(10, TimeUnit.SECONDS)
                .create();

        transferCompensatedProducer = pulsarClient.newProducer(Schema.JSON(TransferCompensatedEvent.class))
                .topic(TopicConfig.TRANSFER_COMPENSATED)
                .producerName("account-transfer-compensated-producer")
                .enableBatching(false)
                .sendTimeout(10, TimeUnit.SECONDS)
                .create();

        // ХОРЕОГРАФИЯ: сам подписывается на payment-failed — никто не командует делать возврат
        paymentFailedConsumer = pulsarClient.newConsumer(Schema.JSON(PaymentFailedEvent.class))
                .topic(TopicConfig.PAYMENT_FAILED)
                .subscriptionName(TopicConfig.ACCOUNT_SERVICE_SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        startPaymentFailedConsumer();
        log.info("✅ Account Service initialized. Balances: {}", balances);
    }

    /**
     * Инициирование перевода.
     * Дебетует счёт и публикует TransferInitiatedEvent.
     */
    public TransferResponse initiateTransfer(TransferRequest request) {
        String transferId = "TRF-" + UUID.randomUUID();

        log.info("Initiating transfer: transferId={}, from={}, to={}, amount={}",
                transferId, request.getFromAccountId(),
                request.getToAccountId(), request.getAmount());

        BigDecimal balance = balances.getOrDefault(request.getFromAccountId(), BigDecimal.ZERO);
        if (balance.compareTo(request.getAmount()) < 0) {
            log.warn("❌ Insufficient funds: account={}, balance={}, requested={}",
                    request.getFromAccountId(), balance, request.getAmount());
            return TransferResponse.builder()
                    .transferId(transferId)
                    .status("REJECTED")
                    .message("Insufficient funds. Balance: " + balance)
                    .build();
        }

        // Дебет счёта
        balances.put(request.getFromAccountId(), balance.subtract(request.getAmount()));
        processedTransfers.add(transferId);

        log.info("✅ Account debited: account={}, newBalance={}",
                request.getFromAccountId(), balances.get(request.getFromAccountId()));

        TransferInitiatedEvent event = TransferInitiatedEvent.builder()
                .transferId(transferId)
                .customerId(request.getCustomerId())
                .fromAccountId(request.getFromAccountId())
                .toAccountId(request.getToAccountId())
                .amount(request.getAmount())
                .currency(request.getCurrency())
                .timestamp(Instant.now())
                .build();

        try {
            transferInitiatedProducer.newMessage()
                    .key(transferId)
                    .value(event)
                    .send();
            log.info("📤 TransferInitiatedEvent published: transferId={}", transferId);
        } catch (PulsarClientException e) {
            // Откат дебета при ошибке публикации
            balances.put(request.getFromAccountId(), balance);
            processedTransfers.remove(transferId);
            log.error("❌ Failed to publish TransferInitiatedEvent, debiting rolled back", e);
            throw new RuntimeException("Failed to initiate transfer", e);
        }

        return TransferResponse.builder()
                .transferId(transferId)
                .status("INITIATED")
                .message("Transfer initiated. Processing asynchronously.")
                .build();
    }

    /**
     * КОМПЕНСИРУЮЩЕЕ ДЕЙСТВИЕ: возврат средств при провале платежа.
     *
     * ХОРЕОГРАФИЯ: вызывается не по команде оркестратора,
     * а как реакция на событие PaymentFailedEvent.
     */
    private void startPaymentFailedConsumer() {
        Thread.ofVirtual().name("account-payment-failed-consumer").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Message<PaymentFailedEvent> message = paymentFailedConsumer.receive();
                    handlePaymentFailed(message);
                } catch (Exception e) {
                    log.error("Error in payment-failed consumer", e);
                }
            }
        });
    }

    private void handlePaymentFailed(Message<PaymentFailedEvent> message) {
        try {
            PaymentFailedEvent event = message.getValue();

            log.info("📨 PaymentFailedEvent received: transferId={}, reason={}",
                    event.getTransferId(), event.getReason());

            // Идемпотентность
            if (processedCompensations.contains(event.getTransferId())) {
                log.warn("⚠️ Compensation already processed for transferId={}", event.getTransferId());
                paymentFailedConsumer.acknowledge(message);
                return;
            }

            // Кредит счёта (возврат средств)
            BigDecimal current = balances.getOrDefault(event.getFromAccountId(), BigDecimal.ZERO);
            balances.put(event.getFromAccountId(), current.add(event.getAmount()));
            processedCompensations.add(event.getTransferId());

            log.info("✅ Account credited (compensation): account={}, newBalance={}",
                    event.getFromAccountId(), balances.get(event.getFromAccountId()));

            TransferCompensatedEvent compensated = TransferCompensatedEvent.builder()
                    .transferId(event.getTransferId())
                    .customerId(event.getCustomerId())
                    .fromAccountId(event.getFromAccountId())
                    .amount(event.getAmount())
                    .currency(event.getCurrency())
                    .reason(event.getReason())
                    .timestamp(Instant.now())
                    .build();

            transferCompensatedProducer.newMessage()
                    .key(event.getTransferId())
                    .value(compensated)
                    .send();

            log.info("📤 TransferCompensatedEvent published: transferId={}", event.getTransferId());

            paymentFailedConsumer.acknowledge(message);

        } catch (Exception e) {
            log.error("Error handling PaymentFailedEvent", e);
            paymentFailedConsumer.negativeAcknowledge(message);
        }
    }

    public Map<String, BigDecimal> getBalances() {
        return Map.copyOf(balances);
    }

    @PreDestroy
    public void cleanup() {
        log.info("Closing Account Service resources");
        closeQuietly(transferInitiatedProducer);
        closeQuietly(transferCompensatedProducer);
        closeQuietly(paymentFailedConsumer);
    }

    private void closeQuietly(AutoCloseable c) {
        try { if (c != null) c.close(); } catch (Exception e) { log.warn("Error closing resource", e); }
    }
}
