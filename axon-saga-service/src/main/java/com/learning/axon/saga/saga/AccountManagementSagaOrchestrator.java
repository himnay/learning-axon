package com.learning.axon.saga.saga;

import com.learning.axon.shared.commands.AccountUpdateCommand;
import com.learning.axon.shared.commands.CancelIssuedChequeBookCommand;
import com.learning.axon.shared.commands.CancelIssuedDebitCardCommand;
import com.learning.axon.shared.commands.IssueChequeBookCommand;
import com.learning.axon.shared.commands.IssueDebitCardCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.AccountActivatedEvent;
import com.learning.axon.shared.events.AccountUpdatedEvent;
import com.learning.axon.shared.events.ChequeBookIssuedEvent;
import com.learning.axon.shared.events.DebitCardCancelledEvent;
import com.learning.axon.shared.events.DebitCardIssuedEvent;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.commandhandling.callbacks.LoggingCallback;
import org.axonframework.commandhandling.gateway.CommandGateway;
import org.axonframework.modelling.saga.SagaEventHandler;
import org.axonframework.modelling.saga.SagaLifecycle;
import org.axonframework.modelling.saga.StartSaga;
import org.axonframework.spring.stereotype.Saga;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

/**
 * GoF: Observer — reacts to events published by various aggregates and sends the next command.
 *
 * <p>Account-opening flow:
 * <ol>
 *   <li>{@code AccountActivatedEvent} → Issue Debit Card</li>
 *   <li>{@code DebitCardIssuedEvent} → Issue Cheque Book</li>
 *   <li>{@code ChequeBookIssuedEvent} → Update Account to COMPLETED</li>
 *   <li>{@code AccountUpdatedEvent} → End Saga</li>
 * </ol>
 *
 * <p>If a step fails, that step and the ones before it are cancelled. The failed step too, because
 * a failure such as a timeout doesn't tell whether the participant did the work. Every rollback
 * cancels the debit card last, and {@code DebitCardCancelledEvent} ends the saga.
 */
@Saga
@Slf4j
public class AccountManagementSagaOrchestrator {

    @Autowired
    private transient CommandGateway commandGateway;

    /**
     * The saga's state, stored between events (Jackson finds it through the getters). An id that is
     * already set means the step was taken, so an event that arrives twice doesn't repeat it.
     */
    @Getter
    private String debitCardId;
    @Getter
    private String chequeBookId;

    @StartSaga
    @SagaEventHandler(associationProperty = "id")
    public void handle(AccountActivatedEvent event) {
        if (debitCardId != null) {
            return;
        }
        log.info("SAGA started — AccountActivatedEvent [{}]", event);
        debitCardId = UUID.randomUUID().toString();
        SagaLifecycle.associateWith("debitCardId", debitCardId);

        IssueDebitCardCommand cmd = IssueDebitCardCommand.builder()
                .accountId(event.getId())
                .debitCardId(debitCardId)
                .build();

        commandGateway.send(cmd, (message, result) -> {
            if (result.isExceptional()) {
                log.error("Debit card issuance failed — rolling back SAGA", result.exceptionResult());
                cancelDebitCard(cmd.getAccountId(), cmd.getDebitCardId());
            }
        });
    }

    @SagaEventHandler(associationProperty = "debitCardId")
    public void handle(DebitCardIssuedEvent event) {
        if (chequeBookId != null) {
            return;
        }
        log.info("SAGA step 2 — DebitCardIssuedEvent [{}]", event);
        chequeBookId = UUID.randomUUID().toString();
        SagaLifecycle.associateWith("chequeBookId", chequeBookId);

        IssueChequeBookCommand cmd = IssueChequeBookCommand.builder()
                .accountId(event.getAccountId())
                .debitCardId(event.getDebitCardId())
                .chequeBookId(chequeBookId)
                .build();

        commandGateway.send(cmd, (message, result) -> {
            if (result.isExceptional()) {
                log.error("Cheque book issuance failed — rolling back SAGA", result.exceptionResult());
                cancelChequeBook(cmd.getAccountId(), cmd.getDebitCardId(), cmd.getChequeBookId());
                cancelDebitCard(cmd.getAccountId(), cmd.getDebitCardId());
            }
        });
    }

    @SagaEventHandler(associationProperty = "chequeBookId")
    public void handle(ChequeBookIssuedEvent event) {
        log.info("SAGA step 3 — ChequeBookIssuedEvent [{}], completing account", event);

        AccountUpdateCommand cmd = AccountUpdateCommand.builder()
                .accountId(event.getAccountId())
                .status(Status.COMPLETED)
                .build();

        commandGateway.send(cmd, (message, result) -> {
            if (result.isExceptional()) {
                log.error("Account update failed — rolling back SAGA", result.exceptionResult());
                cancelChequeBook(event.getAccountId(), event.getDebitCardId(), event.getChequeBookId());
                cancelDebitCard(event.getAccountId(), event.getDebitCardId());
            }
        });
    }

    @SagaEventHandler(associationProperty = "id")
    public void handle(AccountUpdatedEvent event) {
        log.info("SAGA completed — AccountUpdatedEvent [{}]", event);
        SagaLifecycle.end();
    }

    /**
     * Cancels the cheque book again before ending. A card can be issued although its command failed
     * (a timeout); its event then made the saga order a cheque book that nothing else would cancel.
     */
    @SagaEventHandler(associationProperty = "debitCardId")
    public void handle(DebitCardCancelledEvent event) {
        if (chequeBookId != null) {
            cancelChequeBook(event.getAccountId(), event.getDebitCardId(), chequeBookId);
        }
        log.info("SAGA rolled back — DebitCardCancelledEvent [{}]", event);
        SagaLifecycle.end();
    }

    /** A cancellation that fails is only logged. If the debit card's fails, the saga never ends. */
    private void cancelChequeBook(String accountId, String debitCardId, String chequeBookId) {
        commandGateway.send(new CancelIssuedChequeBookCommand(accountId, debitCardId, chequeBookId),
                LoggingCallback.INSTANCE);
    }

    private void cancelDebitCard(String accountId, String debitCardId) {
        commandGateway.send(new CancelIssuedDebitCardCommand(accountId, debitCardId), LoggingCallback.INSTANCE);
    }
}
