package ru.olga.gof.pattern.account.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.olga.gof.pattern.account.dto.TransferRequest;
import ru.olga.gof.pattern.account.dto.TransferResponse;
import ru.olga.gof.pattern.account.service.AccountService;

import java.math.BigDecimal;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    /**
     * Инициировать перевод между счетами.
     * Ответ клиенту — синхронный (перевод инициирован).
     * Дальнейшая обработка — асинхронная через события.
     */
    @PostMapping("/transfers")
    public ResponseEntity<TransferResponse> transfer(@RequestBody TransferRequest request) {
        log.info("Transfer request: from={}, to={}, amount={}",
                request.getFromAccountId(), request.getToAccountId(), request.getAmount());
        return ResponseEntity.ok(accountService.initiateTransfer(request));
    }

    /** Текущие балансы — для тестирования компенсации. */
    @GetMapping("/accounts/balances")
    public ResponseEntity<Map<String, BigDecimal>> balances() {
        return ResponseEntity.ok(accountService.getBalances());
    }
}
