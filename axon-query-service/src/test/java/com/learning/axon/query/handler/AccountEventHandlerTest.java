package com.learning.axon.query.handler;

import com.learning.axon.query.entity.AccountEntity;
import com.learning.axon.query.repository.AccountRepository;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.AccountCreatedEvent;
import com.learning.axon.shared.events.MoneyCreditedEvent;
import com.learning.axon.shared.events.MoneyDebitedEvent;
import com.learning.axon.shared.notifiers.MoneyDebitNotifier;
import com.learning.axon.shared.queries.AccountDetailsQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.axonframework.queryhandling.QueryUpdateEmitter;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AccountEventHandler Unit Tests")
class AccountEventHandlerTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private QueryUpdateEmitter queryUpdateEmitter;

    @InjectMocks
    private AccountEventHandler handler;

    @Test
    @DisplayName("should create account entity on AccountCreatedEvent")
    void on_accountCreatedEvent_shouldSaveEntity() {
        when(accountRepository.existsById("acc-1")).thenReturn(false);

        handler.on(new AccountCreatedEvent("acc-1", 500.0, "USD", Status.CREATED), 0);

        verify(accountRepository).save(account(500.0, 0));
    }

    @Test
    @DisplayName("should keep the current balance when AccountCreatedEvent arrives again")
    void on_accountCreatedEventAgain_shouldSkip() {
        when(accountRepository.existsById("acc-1")).thenReturn(true);

        handler.on(new AccountCreatedEvent("acc-1", 500.0, "USD", Status.CREATED), 0);

        verify(accountRepository, never()).save(any());
    }

    @Test
    @DisplayName("should update balance and emit subscription update on MoneyCreditedEvent")
    void on_moneyCreditedEvent_shouldUpdateAndEmit() {
        givenStored(account(100.0, 1));

        handler.on(new MoneyCreditedEvent("acc-1", 50.0, "USD"), 2);

        verify(accountRepository).save(account(150.0, 2));
        verify(queryUpdateEmitter).emit(eq(AccountDetailsQuery.class), any(), eq(account(150.0, 2)));
    }

    @Test
    @DisplayName("should update balance and emit a debit notification on MoneyDebitedEvent")
    void on_moneyDebitedEvent_shouldUpdateAndEmit() {
        givenStored(account(100.0, 1));

        handler.on(new MoneyDebitedEvent("acc-1", 30.0, "USD"), 2);

        verify(accountRepository).save(account(70.0, 2));
        verify(queryUpdateEmitter).emit(eq(MoneyDebitNotifier.class), any(), eq(account(70.0, 2)));
    }

    @Test
    @DisplayName("should neither update nor notify when an event arrives twice")
    void on_duplicateEvent_shouldSkip() {
        when(accountRepository.findById("acc-1")).thenReturn(Optional.of(account(150.0, 2)));

        handler.on(new MoneyCreditedEvent("acc-1", 50.0, "USD"), 2);

        verify(accountRepository, never()).save(any());
        verifyNoInteractions(queryUpdateEmitter);
    }

    private void givenStored(AccountEntity account) {
        when(accountRepository.findById("acc-1")).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private static AccountEntity account(double balance, long lastSequenceNumber) {
        return AccountEntity.builder().id("acc-1").accountBalance(balance).currency("USD")
                .status(Status.CREATED).lastSequenceNumber(lastSequenceNumber).build();
    }
}
