package com.learning.axon.query.handler;

import com.learning.axon.query.entity.AccountEntity;
import com.learning.axon.query.repository.AccountRepository;
import com.learning.axon.shared.events.*;
import com.learning.axon.shared.notifiers.MoneyDebitNotifier;
import com.learning.axon.shared.queries.AccountDetailsQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.config.ProcessingGroup;
import org.axonframework.eventhandling.EventHandler;
import org.axonframework.eventhandling.SequenceNumber;
import org.axonframework.queryhandling.QueryHandler;
import org.axonframework.queryhandling.QueryUpdateEmitter;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * GoF: Observer — subscribes to domain events arriving via AMQP and maintains the read-model projection.
 *
 * <p>Processing group "amqpEvents" is wired to the AMQP message source in application.yml.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ProcessingGroup("amqpEvents")
public class AccountEventHandler {

    private final AccountRepository accountRepository;
    private final QueryUpdateEmitter queryUpdateEmitter;

    @EventHandler
    public void on(AccountCreatedEvent event, @SequenceNumber long sequenceNumber) {
        log.info("Handling AccountCreatedEvent [{}]", event);
        if (accountRepository.existsById(event.getId())) {
            log.info("Account [{}] already exists: event skipped", event.getId());
            return;
        }
        accountRepository.save(AccountEntity.builder()
                .id(event.getId())
                .accountBalance(event.getAccountBalance())
                .currency(event.getCurrency())
                .status(event.getStatus())
                .lastSequenceNumber(sequenceNumber)
                .build());
    }

    @EventHandler
    public void on(AccountActivatedEvent event, @SequenceNumber long sequenceNumber) {
        log.info("Handling AccountActivatedEvent [{}]", event);
        update(event.getId(), sequenceNumber, account -> account.setStatus(event.getStatus()));
    }

    @EventHandler
    public void on(AccountHeldEvent event, @SequenceNumber long sequenceNumber) {
        log.info("Handling AccountHeldEvent [{}]", event);
        update(event.getId(), sequenceNumber, account -> account.setStatus(event.getStatus()));
    }

    /** Also notifies the subscribers of {@code /notify/credit/{accountId}}. */
    @EventHandler
    public void on(MoneyCreditedEvent event, @SequenceNumber long sequenceNumber) {
        log.info("Handling MoneyCreditedEvent [{}]", event);
        update(event.getId(), sequenceNumber,
                account -> account.setAccountBalance(account.getAccountBalance() + event.getCreditAmount()))
                .ifPresent(account -> queryUpdateEmitter.emit(
                        AccountDetailsQuery.class,
                        query -> query.id().equals(event.getId()),
                        account));
    }

    /** Also notifies the subscribers of {@code /notify/debit/{accountId}}. */
    @EventHandler
    public void on(MoneyDebitedEvent event, @SequenceNumber long sequenceNumber) {
        log.info("Handling MoneyDebitedEvent [{}]", event);
        update(event.getId(), sequenceNumber,
                account -> account.setAccountBalance(account.getAccountBalance() - event.getDebitAmount()))
                .ifPresent(account -> queryUpdateEmitter.emit(
                        MoneyDebitNotifier.class,
                        notifier -> notifier.id().equals(event.getId()),
                        account));
    }

    /**
     * Applies one event to the account's row, unless the row already contains it: RabbitMQ delivers
     * at least once, so the same event can arrive again. Empty means it was skipped.
     */
    private Optional<AccountEntity> update(String id, long sequenceNumber, Consumer<AccountEntity> change) {
        AccountEntity account = accountRepository.findById(id)
                .orElseThrow(() -> new IllegalStateException("Account [" + id + "] not found in read-model"));
        if (sequenceNumber <= account.getLastSequenceNumber()) {
            log.info("Event {} of account [{}] is already applied: skipped", sequenceNumber, id);
            return Optional.empty();
        }
        change.accept(account);
        account.setLastSequenceNumber(sequenceNumber);
        return Optional.of(accountRepository.save(account));
    }

    // ── Query handlers ────────────────────────────────────────────────────────

    /** Initial result of the credit subscription query: the subscribed account, if it exists. */
    @QueryHandler
    public List<AccountEntity> handle(AccountDetailsQuery query) {
        return accountRepository.findById(query.id()).map(List::of).orElseGet(List::of);
    }

    /**
     * Second scatter-gather answer: the balance plus 10, so the two responses differ. It builds a
     * copy, because the entity {@code findById} returns is managed and must not be modified here.
     */
    @QueryHandler(queryName = "scatter-gather")
    public AccountEntity handleScatterGather(String accountId) {
        AccountEntity entity = accountRepository.findById(accountId).orElse(new AccountEntity());
        return AccountEntity.builder()
                .id(entity.getId())
                .accountBalance(entity.getAccountBalance() + 10)
                .currency(entity.getCurrency())
                .status(entity.getStatus())
                .lastSequenceNumber(entity.getLastSequenceNumber())
                .build();
    }

    /** Initial result of the debit subscription query. */
    @QueryHandler
    public AccountEntity handle(MoneyDebitNotifier notifier) {
        return accountRepository.findById(notifier.id()).orElse(new AccountEntity());
    }
}
