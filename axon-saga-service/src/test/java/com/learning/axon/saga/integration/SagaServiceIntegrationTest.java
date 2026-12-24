package com.learning.axon.saga.integration;

import com.learning.axon.saga.saga.AccountManagementSagaOrchestrator;
import com.learning.axon.saga.service.AccountCommandService;
import com.learning.axon.shared.commands.CancelIssuedChequeBookCommand;
import com.learning.axon.shared.commands.CancelIssuedDebitCardCommand;
import com.learning.axon.shared.commands.IssueChequeBookCommand;
import com.learning.axon.shared.commands.IssueDebitCardCommand;
import com.learning.axon.shared.enums.Status;
import com.learning.axon.shared.events.AccountUpdatedEvent;
import com.learning.axon.shared.events.ChequeBookCancelledEvent;
import com.learning.axon.shared.events.ChequeBookIssuedEvent;
import com.learning.axon.shared.events.DebitCardCancelledEvent;
import com.learning.axon.shared.events.DebitCardIssuedEvent;
import com.learning.axon.shared.models.AccountCreateRequest;
import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.eventhandling.gateway.EventGateway;
import org.axonframework.eventsourcing.eventstore.EventStore;
import org.axonframework.modelling.saga.AssociationValue;
import org.axonframework.modelling.saga.repository.SagaStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Runs the saga for real: tracking processor, JPA event store and JSON saga store. The debit-card
 * and cheque-book services are other processes, so a small stand-in answers their commands here.
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Saga Service Integration Tests")
class SagaServiceIntegrationTest {

    /** The stand-in refuses to issue a cheque book for an account in this currency. */
    private static final String FAILING_CURRENCY = "XXX";

    @Autowired
    private AccountCommandService accountCommandService;

    @Autowired
    private EventStore eventStore;

    @Autowired
    private SagaStore<Object> sagaStore;

    @Autowired
    private Participants participants;

    @Test
    @DisplayName("a successful saga completes the account and ends")
    void happyPath_completesAccount() {
        String accountId = openAccount("EUR");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(eventsOf(accountId)).contains(new AccountUpdatedEvent(accountId, Status.COMPLETED));
            assertThat(activeSagas(accountId)).isEmpty();
        });
    }

    @Test
    @DisplayName("a failed cheque book cancels the debit card, leaves the account open and ends the saga")
    void chequeBookFails_rollsBack() {
        String accountId = openAccount(FAILING_CURRENCY);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(participants.cancelledCards).contains(accountId);
            assertThat(activeSagas(accountId)).isEmpty();
        });
        assertThat(eventsOf(accountId)).noneMatch(AccountUpdatedEvent.class::isInstance);
    }

    private String openAccount(String currency) {
        return accountCommandService.createAccount(new AccountCreateRequest(500, currency));
    }

    private List<Object> eventsOf(String accountId) {
        return eventStore.readEvents(accountId).asStream().<Object>map(event -> event.getPayload()).toList();
    }

    private Set<String> activeSagas(String accountId) {
        return sagaStore.findSagas(AccountManagementSagaOrchestrator.class, new AssociationValue("id", accountId));
    }

    /** Stand-in for the debit-card and cheque-book services. */
    static class Participants {

        private final EventGateway eventGateway;
        private final EventStore eventStore;
        private final Set<String> cancelledCards = ConcurrentHashMap.newKeySet();

        Participants(EventGateway eventGateway, EventStore eventStore) {
            this.eventGateway = eventGateway;
            this.eventStore = eventStore;
        }

        @CommandHandler
        void on(IssueDebitCardCommand cmd) {
            eventGateway.publish(new DebitCardIssuedEvent(cmd.getAccountId(), cmd.getDebitCardId()));
        }

        @CommandHandler
        void on(CancelIssuedDebitCardCommand cmd) {
            cancelledCards.add(cmd.getAccountId());
            eventGateway.publish(new DebitCardCancelledEvent(cmd.getAccountId(), cmd.getDebitCardId()));
        }

        @CommandHandler
        void on(IssueChequeBookCommand cmd) {
            boolean refuse = eventStore.readEvents(cmd.getAccountId()).asStream()
                    .anyMatch(event -> event.getPayload().toString().contains("currency=" + FAILING_CURRENCY));
            if (refuse) {
                throw new IllegalStateException("cheque book refused");
            }
            eventGateway.publish(new ChequeBookIssuedEvent(
                    cmd.getAccountId(), cmd.getDebitCardId(), cmd.getChequeBookId()));
        }

        @CommandHandler
        void on(CancelIssuedChequeBookCommand cmd) {
            eventGateway.publish(new ChequeBookCancelledEvent(
                    cmd.getAccountId(), cmd.getDebitCardId(), cmd.getChequeBookId()));
        }
    }

    @TestConfiguration
    static class ParticipantsConfig {

        @Bean
        Participants participants(EventGateway eventGateway, EventStore eventStore) {
            return new Participants(eventGateway, eventStore);
        }
    }
}
