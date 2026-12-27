# <span style="color:hsl(161,80%,58%)">Learning Axon — CQRS + Event Sourcing + Saga</span>

<img src="https://raw.githubusercontent.com/AxonFramework/.github/main/images/AxonFrameworkLogo-2025.png" alt="Axon Framework" width="300"/>

This project shows **CQRS**, **event sourcing** and the **saga pattern** in running code, with Axon Framework 4.13, Spring Boot 4.1.2 and Java 27 (as of 2026). The domain is kept small on purpose: open a bank account, credit and debit money, and hand out a debit card and a cheque book.

Sections 1 to 5 follow one account through the system: a command changes it, an event records the change, a query reads it, and a saga finishes opening it or rolls back. The later sections are for looking things up.

---

<a id="table-of-contents"></a>
## <span style="color:hsl(299,80%,58%)"><a name="h-00-table-of-contents"><img src="images/icons/heading/README/00-table-of-contents.svg" height="36" align="middle" alt="Table of Contents"></a></span>

1. 💡 [Why CQRS and Event Sourcing?](#why-cqrs-and-event-sourcing)
2. 🏗️ [Component Architecture](#component-architecture)
3. 🔹 [The Command Side — Aggregates and Event Sourcing](#the-command-side--aggregates-and-event-sourcing)
4. 🤖 [The Query Side — Projections and Read Models](#the-query-side--projections-and-read-models)
5. 🔀 [The Saga — Orchestrating a Multi-Step Business Process](#the-saga--orchestrating-a-multi-step-business-process)
6. 🌐 [axon-shared — The Contract Between Services](#axon-shared--the-contract-between-services)
7. 🚧 [What This Demo Leaves Out](#what-this-demo-leaves-out)
8. 🚀 [Quick Start](#quick-start)
9. 📚 [API Reference](#api-reference)
10. 🧪 [Tests](#tests)
11. 📈 [Monitoring](#monitoring)
12. 🧰 [Versions and Patterns](#versions-and-patterns)

---

<a id="why-cqrs-and-event-sourcing"></a>
## <span style="color:hsl(76,80%,58%)">1. 💡 <a name="h-01-why-cqrs-and-event-sourcing"><img src="images/icons/heading/README/01-why-cqrs-and-event-sourcing.svg" height="36" align="middle" alt="Why CQRS and Event Sourcing?"></a></span>

Most applications keep one row per account and overwrite it. That is simple, but it has two weaknesses. The row says that the balance is -350, not how it got there. And the same table has to serve both the rules for changing an account and every screen that shows one.

### <span style="color:hsl(20,80%,58%)">Event sourcing: store what happened</span>

With event sourcing, the application never overwrites the balance. It stores each change as an **event**, a fact that is never modified. This is the history of the account we will follow:

<img src="images/tables/README/event-sourcing-store-what-happened.webp" width="700" alt="Table: Event sourcing: store what happened (0, 1, 2, 3, 4)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Event sourcing: store what happened -->
| No. | Event | Balance after it | Status after it |
|---|---|---|---|
| 0 | `AccountCreatedEvent` (500 USD) | 500 | `CREATED` |
| 1 | `AccountActivatedEvent` | 500 | `ACTIVATED` |
| 2 | `MoneyCreditedEvent` (150 USD) | 650 | `ACTIVATED` |
| 3 | `MoneyDebitedEvent` (1000 USD) | -350 | `ACTIVATED` |
| 4 | `AccountHeldEvent` | -350 | `HOLD` |

</details>

Only the first two columns are stored. The other two are calculated: read the events in order, and the current state comes out. The place where the events are stored is the **event store**. It only ever grows, so it is also a complete audit trail.

### <span style="color:hsl(80,80%,50%)">CQRS: separate changing from reading</span>

The event store is good at answering "may this account be debited?", because that needs one account's history. It is bad at answering "show me this balance", because it would have to add up the events every time.

**CQRS** (Command Query Responsibility Segregation) therefore uses two models:

- The **command side** accepts requests to change something (*commands*), checks them, and stores events.
- The **query side** listens to those events and keeps a plain table that is easy to read.

<p align="center">
  <img src="image/cqrs-separate-stores.png" alt="CQRS: validation, commands, domain logic and persistence write to a write store, which feeds a separate read store that serves queries" width="560"/>
</p>

<p align="center"><sub>Separate write and read stores, the shape used here (event store on the command side, a JPA read model on the query side). Diagram: <a href="https://learn.microsoft.com/azure/architecture/patterns/cqrs">Azure Architecture Center — CQRS pattern</a>, CC BY 4.0.</sub></p>

The two patterns fit together well, because the events the command side stores are exactly what the query side needs to hear. The price is that the query side is always a moment behind. [Section 4](#the-query-side--projections-and-read-models) shows what that means for a client.

---

<a id="component-architecture"></a>
## <span style="color:hsl(129,80%,58%)">2. 🏗️ <a name="h-02-component-architecture"><img src="images/icons/heading/README/02-component-architecture.svg" height="36" align="middle" alt="Component Architecture"></a></span>

<a id="modules"></a>

There are five Spring Boot services and one shared library:

<img src="images/tables/README/there-are-five-spring-boot-services-and-one-shared.webp" width="700" alt="Table: There are five Spring Boot services and one shared library (axon-command-service, axon-query-service, axon-saga-service, axon-debit-card-service, axon-cheque-book-service, axon-shared)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: There are five Spring Boot services and one shared library -->
| Module | What it does | Port |
|---|---|---|
| `axon-command-service` | Command side: the `AccountAggregate`, its event store, and the publisher that sends events to RabbitMQ | 8080 |
| `axon-query-service` | Query side: receives the events and keeps the table `account_details` | 8085 |
| `axon-saga-service` | Opens an account in several steps: its own simpler `AccountAggregate` and the saga | 8082 |
| `axon-debit-card-service` | Takes part in the saga: issues and cancels debit cards | 8083 |
| `axon-cheque-book-service` | Takes part in the saga: issues and cancels cheque books | 8090 |
| `axon-shared` | The commands, events and queries the services exchange | — |

</details>

They form two separate groups:

<img src="images/diagrams/readme-01-component-architecture.jpg" width="1000" alt="Component Architecture">

**Group 1** is complete. The command service and the query service share no database and never call each other. They only have the events in common.

**Group 2** has no connection between its processes yet (the dotted lines). Every service has its own in-memory command bus, so if you start all three, the saga's first command finds no handler (`NoHandlerForCommandException`). The saga itself is real and runs in the tests, where stand-ins answer its commands. [Section 7](#what-this-demo-leaves-out) says what connecting the processes would take.

---

<a id="the-command-side--aggregates-and-event-sourcing"></a>
## <span style="color:hsl(266,80%,58%)">3. 🔹 <a name="h-03-the-command-side-aggregates-and-event-sourcing"><img src="images/icons/heading/README/03-the-command-side-aggregates-and-event-sourcing.svg" height="36" align="middle" alt="The Command Side — Aggregates and Event Sourcing"></a></span>

### <span style="color:hsl(20,80%,58%)">An aggregate decides and records</span>

An **aggregate** is the object that protects one thing's rules, here one bank account. Axon handles one command at a time for each account. `AccountAggregate` has two kinds of methods, and keeping them apart is the most important rule in this project:

- A [`@CommandHandler`][CommandHandler] **decides**. It checks the command and calls [`apply(event)`][AggregateLifecycle] for whatever happens as a result. It never changes a field itself.
- An [`@EventSourcingHandler`][EventSourcingHandler] **records**. It copies the event into the fields. It never decides, rejects, logs or calls anything.

This is how a debit works:

```java
@CommandHandler
protected void on(DebitMoneyCommand cmd) {
    requireAccountCurrency(cmd.getCurrency());
    boolean wasOverdrawn = accountBalance < 0;
    AggregateLifecycle.apply(
            new MoneyDebitedEvent(cmd.getId(), cmd.getDebitAmount(), cmd.getCurrency()));
    if (!wasOverdrawn && accountBalance < 0) {
        AggregateLifecycle.apply(new AccountHeldEvent(cmd.getId(), Status.HOLD));
    }
}

@EventSourcingHandler
protected void on(MoneyDebitedEvent event) {
    this.accountBalance -= event.getDebitAmount();
}
```

`apply()` runs the event sourcing handler at once, so `accountBalance` is already the new balance when the `if` looks at it. Debiting 1000 from 650 therefore produces events 3 and 4 of our table.

The other rules are written the same way: an opening balance above 100 activates the account, a credit that clears an overdraft activates it again, and money in another currency is rejected with status 400.

### <span style="color:hsl(80,80%,50%)">Loading an account means running its events again</span>

The fields live only in memory. When a command arrives for an account that isn't there, Axon creates an empty `AccountAggregate` and runs the event sourcing handlers over all stored events, oldest first. Then it calls the command handler.

That is the reason for the strict rule above. An event sourcing handler runs again **every time the account is loaded**, perhaps years later:

- If it sent an e-mail, the customer would get the mail again with every load.
- If it threw an exception, the account could never be loaded again.
- If it contained a business rule, changing the rule would seem to change the past.

(Axon ignores `apply()` during loading, so a rule in an event sourcing handler doesn't store its events twice. It is still hard to follow, which is why this project keeps rules in the command handlers.)

### <span style="color:hsl(300,70%,60%)">Snapshots keep loading fast</span>

An account with thousands of events would load slowly. So Axon can store a **snapshot**, a copy of the fields, and later load the snapshot plus only the events after it. `AxonSnapshotConfig` takes one after every 3 events (`axon.snapshot.threshold.limit`), far too often for real use but easy to see in a demo:

```java
@Aggregate(snapshotTriggerDefinition = "accountSnapshotTrigger", cache = "eventCache")
public class AccountAggregate { ... }

@Bean
public SnapshotTriggerDefinition accountSnapshotTrigger(
        Snapshotter snapshotter,
        @Value("${axon.snapshot.threshold.limit:3}") int snapshotThreshold) {
    return new EventCountSnapshotTriggerDefinition(snapshotter, snapshotThreshold);
}
```

The `eventCache` ([`WeakReferenceCache`][WeakReferenceCache]) goes one step further: it keeps recently used accounts in memory, so they often need no loading at all.

Snapshots only speed things up; the events stay. That is why `GET /bank-accounts/{accountId}/events` calls `readEvents(id, 0)`: plain `readEvents(id)` would start at the latest snapshot and hide the older events.

### <span style="color:hsl(165,80%,45%)">Replay: rebuild something from the events</span>

Because all events are kept, anything that was calculated from them can be thrown away and calculated again. The command service has a small example, `AccountActivityProjection`, which counts the events of each account in memory.

It is fed by a [`TrackingEventProcessor`][TrackingEventProcessor]. This processor reads the event store at its own pace and remembers its position in a **token**. `POST /bank-accounts/replay` stops the processor, sets the token back to the start and starts it again:

```java
TrackingEventProcessor tep = trackingProcessor();
tep.shutDown();
try {
    tep.resetTokens();
} finally {
    tep.start();
}
```

Before the replay Axon calls the projection's [`@ResetHandler`][ResetHandler], which clears the counts. Without it, every replay would double them.

A replay runs [`@EventHandler`][EventHandler] methods again, so the warning about side effects applies here too: never replay a handler that sends mail or money.

---

<a id="the-query-side--projections-and-read-models"></a>
## <span style="color:hsl(149,80%,58%)">4. 🤖 <a name="h-04-the-query-side-projections-and-read-models"><img src="images/icons/heading/README/04-the-query-side-projections-and-read-models.svg" height="36" align="middle" alt="The Query Side — Projections and Read Models"></a></span>

The query service keeps one table, `account_details`, with one row per account. Such a table, calculated from events, is called a **projection** or **read model**. `AccountEventHandler` has one method per event type and updates the row.

### <span style="color:hsl(20,80%,58%)">From a command to a query</span>

This is what happens when 150 USD are credited to our account:

<img src="images/diagrams/readme-02-from-a-command-to-a-query.jpg" width="1000" alt="From a command to a query">

### <span style="color:hsl(80,80%,50%)">The read model is always a little behind</span>

The client got its `200 OK` before the query service had seen the event. Usually the gap is a few milliseconds. If the query service is down, the events wait in its durable queue, and the gap lasts until it is back. This is called **eventual consistency**, and a client has to be built for it.

`lastSequenceNumber` in the answer shows how far a row has come. Events are numbered from 0 for each account, so `2` means that events 0, 1 and 2 are included. A client that wants to see its own change can ask again until the number is high enough, or subscribe to updates (see below).

### <span style="color:hsl(300,70%,60%)">An event can arrive twice</span>

RabbitMQ delivers every message *at least* once. If the query service crashes after saving the row but before confirming the message, the same event comes again, and a naive handler would credit the 150 USD twice.

The sequence number solves this as well. Every handler goes through one method:

```java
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
```

The balance and the number are in the same row and are saved together, so they can't disagree. The handlers get the number from Axon through a [`@SequenceNumber`][SequenceNumber] parameter.

### <span style="color:hsl(165,80%,45%)">How the events get from RabbitMQ to the handlers</span>

Axon knows two ways to feed event handlers:

<img src="images/tables/README/axon-knows-two-ways-to-feed-event-handlers.webp" width="700" alt="Table: Axon knows two ways to feed event handlers (Gets events by, Remembers its position in, Can replay, Used for)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Axon knows two ways to feed event handlers -->
| | Tracking processor | Subscribing processor |
|---|---|---|
| Gets events by | reading the event store itself | being called for each event |
| Remembers its position in | a token | nothing; here the RabbitMQ queue does it |
| Can replay | yes | no |
| Used for | `AccountActivityProjection`, the saga | `AccountEventHandler` |

</details>

The query service uses a subscribing processor, because its events come from a queue. `AmqpEventListener` declares the exchange, the queue and the binding, and hands each message to Axon through a [`SpringAMQPMessageSource`][SpringAMQPMessageSource]. In `application.yml` that source is connected to the processing group `amqpEvents`, the group `AccountEventHandler` belongs to.

On the other side, `AmqpPublisherConfig` creates the [`SpringAMQPPublisher`][SpringAMQPPublisher] by hand. The Axon AMQP extension 4.12 would normally do that, but on Spring Boot 4 it silently doesn't ([why](MIGRATION-AXON5.md#what-was-the-spring-boot-4-incompatibility--and-is-it-fixed)).

### <span style="color:hsl(45,80%,50%)">Four ways to ask</span>

`AccountQueryController` shows the query styles Axon offers. In each, the controller sends a query object, and Axon finds the [`@QueryHandler`][QueryHandler] for it.

<img src="images/tables/README/four-ways-to-ask.webp" width="700" alt="Table: Four ways to ask (Point-to-point, Subscription, Scatter-gather, No Axon at all)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Four ways to ask -->
| Style | Endpoint | What happens |
|---|---|---|
| Point-to-point | `GET /{id}/details` | One handler answers |
| Subscription | `GET /notify/credit/{id}`, `GET /notify/debit/{id}` | The connection stays open, and the client receives the account after every credit (or debit) |
| Scatter-gather | `GET /scatter/{id}` | All handlers with the name `scatter-gather` answer, and the answers are collected for up to 10 seconds. There are two here; the second adds 10 to the balance so that you can tell them apart |
| No Axon at all | `GET /{id}` | The controller's service reads the table directly |

</details>

The last one is a reminder that a simple lookup needs no query bus. The bus pays off with subscriptions, or when the handler runs in another process.

A subscription works because `AccountEventHandler` calls `queryUpdateEmitter.emit(...)` after a credit, with a condition that selects the subscribers of that account. The stream starts with the next change; the current state is not sent first.

---

<a id="the-saga--orchestrating-a-multi-step-business-process"></a>
## <span style="color:hsl(116,80%,58%)">5. 🔀 <a name="h-05-the-saga-orchestrating-a-multi-step-business-process"><img src="images/icons/heading/README/05-the-saga-orchestrating-a-multi-step-business-process.svg" height="36" align="middle" alt="The Saga — Orchestrating a Multi-Step Business Process"></a></span>

### <span style="color:hsl(20,80%,58%)">The problem: one process, three services</span>

Opening an account in the saga service takes several steps: create and activate the account, issue a debit card, issue a cheque book, mark the account as completed. Each step belongs to a different aggregate in a different service with its own database. No single transaction can cover them all.

A **saga** replaces that transaction. It listens for events and answers each one with the next command. If a step fails, it sends commands that undo the earlier steps. These are called **compensating commands**.

### <span style="color:hsl(80,80%,50%)">When everything works</span>

`POST /bank-accounts` on the saga service creates the account. The client gets its answer immediately, and the saga works in the background:

<img src="images/diagrams/readme-03-when-everything-works.jpg" width="1000" alt="When everything works">

Every arrow into the saga is a [`@SagaEventHandler`][SagaEventHandler] method in `AccountManagementSagaOrchestrator`. The first one also carries [`@StartSaga`][StartSaga], and the last one calls [`SagaLifecycle.end()`][SagaLifecycle].

### <span style="color:hsl(300,70%,60%)">How an event finds its saga</span>

Many accounts are opened at the same time, and each has its own saga instance, stored in the database between events. When a `DebitCardIssuedEvent` arrives, Axon has to find the right one. It uses **associations**, pairs of a name and a value that belong to an instance:

1. The saga starts with the association `id` = the account id.
2. Before issuing the card, it makes up a card id and adds the association `debitCardId`.
3. `DebitCardIssuedEvent` contains that card id. Its handler says `associationProperty = "debitCardId"`, so Axon looks for the saga with the same value.
4. The cheque book works the same way with `chequeBookId`.

The card service knows nothing about sagas. It only repeats the id it was given.

### <span style="color:hsl(165,80%,45%)">When a step fails</span>

If the cheque book can't be issued, the customer must not keep a card for a half-opened account:

<img src="images/diagrams/readme-04-when-a-step-fails.jpg" width="977" alt="When a step fails">

A database rollback makes a change disappear. Compensation doesn't: the card's event store now contains `DebitCardIssuedEvent` **and** `DebitCardCancelledEvent`. For a moment the card really existed, and other services may have seen it. That is what you give up when you replace one transaction with a saga.

Three details make the rollback reliable:

- **The failed step is cancelled too.** A failure such as a timeout doesn't say whether the cheque book was issued. So the saga cancels it in any case.
- **Cancelling something that was never issued also works.** The cancel handler has [`@CreationPolicy(CREATE_IF_MISSING)`][CreationPolicy], so it stores the cancellation even if there is nothing to cancel. The saga always gets its `DebitCardCancelledEvent` and can end. An issue command that arrives late finds the id in use and is refused.
- **The cheque book is cancelled once more at the end.** If the *card* command timed out but the card was issued, its `DebitCardIssuedEvent` still makes the saga order a cheque book. So when `DebitCardCancelledEvent` arrives, the saga cancels any cheque book it ordered, and only then ends. Cancelling a second time changes nothing.

### <span style="color:hsl(45,80%,50%)">When an event arrives twice</span>

An event can reach the saga twice, just as in the query service. A second `AccountActivatedEvent` must not produce a second card. The saga therefore remembers the ids it made up, and an id that is already set means that the step has been taken:

```java
@StartSaga
@SagaEventHandler(associationProperty = "id")
public void handle(AccountActivatedEvent event) {
    if (debitCardId != null) {
        return;
    }
    debitCardId = UUID.randomUUID().toString();
    SagaLifecycle.associateWith("debitCardId", debitCardId);
    // ... send IssueDebitCardCommand
}
```

These fields are saved with the saga as JSON. The `CommandGateway` is `transient`, because it belongs to the application and not to the saga's state; Spring injects it again each time the saga is loaded.

### <span style="color:hsl(260,60%,65%)">Deadlines: doing something later</span>

A **deadline** is a message to yourself in the future. The saga service's `AccountAggregate` has one: `AccountInactiveCommand` schedules it, and 60 seconds later the account becomes `INACTIVE`.

```java
@CommandHandler
public void on(AccountInactiveCommand cmd, DeadlineManager deadlineManager) {
    deadlineManager.schedule(Duration.ofSeconds(60), HOLD_DEADLINE, cmd.getAccountId());
}

@DeadlineHandler(deadlineName = HOLD_DEADLINE)
public void onHoldDeadline(String accountId) {
    AggregateLifecycle.apply(new AccountInactiveEvent(accountId, Status.INACTIVE));
}
```

Nothing sends `AccountInactiveCommand` yet, so for now you only see this in `AccountAggregateTest`, which moves the clock forward. The [`SimpleDeadlineManager`][SimpleDeadlineManager] used here keeps deadlines in memory and loses them on a restart. [`DbSchedulerDeadlineManager`][DbSchedulerDeadlineManager], [`JobRunrDeadlineManager`][JobRunrDeadlineManager] and [`QuartzDeadlineManager`][QuartzDeadlineManager] can store them.

---

<a id="axon-shared--the-contract-between-services"></a>
## <span style="color:hsl(84,80%,58%)">6. 🌐 <a name="h-06-axon-shared-the-contract-between-services"><img src="images/icons/heading/README/06-axon-shared-the-contract-between-services.svg" height="36" align="middle" alt="axon-shared — The Contract Between Services"></a></span>

`axon-shared` is a plain library with the messages all services use, and no business logic:

<img src="images/tables/README/axon-shared-the-contract-between-services.webp" width="700" alt="Table: Axon-shared — The Contract Between Services (commands, events, queries, notifiers, models, enums)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Axon-shared — The Contract Between Services -->
| Package | Contents |
|---|---|
| `commands` | Requests to change something. [`@TargetAggregateIdentifier`][TargetAggregateIdentifier] marks the id of the aggregate that should handle the command |
| `events` | Facts. They have no setters |
| `queries`, `notifiers` | The query objects from [section 4](#the-query-side--projections-and-read-models) |
| `models` | The JSON bodies of the REST endpoints, with validation rules |
| `enums` | `Status`, used by every aggregate and by the read model |

</details>

### <span style="color:hsl(20,80%,58%)">Changing an event class</span>

Events are stored as JSON and stay in the event store for good. A changed class must still be able to read what the old class wrote:

<img src="images/tables/README/changing-an-event-class.webp" width="700" alt="Table: Changing an event class (Add a field, Remove a field, Rename a field, Rename or move the class)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Changing an event class -->
| Change to the class | Reading old events | Why |
|---|---|---|
| Add a field | works; the field is `null` or 0 | It is missing in the old JSON, so handlers must expect the empty value |
| Remove a field | fails | Axon's JSON serializer rejects fields it doesn't know |
| Rename a field | fails | The same: the old name is unknown |
| Rename or move the class | **the event is silently skipped** | The full class name is stored with the event. Axon doesn't find the old name, no handler matches, and the balance is simply wrong |

</details>

Adding a field has a catch as well: a service that still has the old class fails on the new events. So update the services that read an event before the one that writes it.

If you do need one of the other changes, Axon's answer is an **upcaster**: code that rewrites the old JSON while it is being read. It goes together with a `@Revision` number on the event class. This project has neither yet.

---

<a id="what-this-demo-leaves-out"></a>
## 7. 🚧 <a name="h-07-what-this-demo-leaves-out"><img src="images/icons/heading/README/07-what-this-demo-leaves-out.svg" height="36" align="middle" alt="What This Demo Leaves Out"></a>

These gaps are fine for learning, but not for production:

- **RabbitMQ and the database don't commit together.** The event is published just before the database commits. If that commit fails, the query service has seen an event that doesn't exist. If RabbitMQ is down, the command fails. The usual cure is to publish from a tracking processor, which reads only committed events and continues where it stopped.
- **A failed read-model update is lost.** If a handler in the query service throws, Axon logs the error and the message counts as done. That row then stays wrong. Better: let the listener fail and send the message to a dead-letter queue.
- **The read model can't be rebuilt.** RabbitMQ forgets a message once it is processed, and the replay endpoint only feeds `AccountActivityProjection`. A rebuild would have to read the command service's event store.
- **A saga can wait forever.** If a participant accepts a command but never answers, nothing happens. A deadline in the saga would notice. A compensating command that fails is only logged; if it was the card's, the saga stays open.
- **A late success can beat the rollback.** If the cheque book command times out but the cheque book was issued, `ChequeBookIssuedEvent` still completes the account while the saga cancels the card and the cheque book. This can't happen while commands run in the same process, as in the tests. Across processes the saga would have to remember that it is rolling back.
- **Everything is in memory.** All databases are H2 in memory, so a restart of one service loses its data. If you restart only the query service, it no longer knows the older accounts.
- **Amounts are `double`.** Real money needs `BigDecimal` or whole cents.

**Connecting the saga's processes** takes more than adding Axon Server, which `docker-compose.yml` already contains. Every service leaves out `axon-server-connector` and sets `axon.axonserver.enabled: false`, so both would have to change. And the command service and the saga service both handle `CreateAccountCommand`, so on a shared bus they would compete for it. The two need separate names, or separate Axon Server contexts, first.

---

<a id="quick-start"></a>
## 8. 🚀 <a name="h-08-quick-start"><img src="images/icons/heading/README/08-quick-start.svg" height="36" align="middle" alt="Quick Start"></a>

You need Java 27, Maven and Docker. Start RabbitMQ and build the project:

```bash
docker compose up -d rabbitmq
mvn clean verify
```

Start the command service and the query service in two terminals:

```bash
java -jar axon-command-service/target/axon-command-service-0.0.1-SNAPSHOT.jar
java -jar axon-query-service/target/axon-query-service-0.0.1-SNAPSHOT.jar
```

Now follow the account from section 1:

```bash
# create it; the answer is the account id
ID=$(curl -s -X POST localhost:8080/bank-accounts \
  -H 'Content-Type: application/json' -d '{"startingBalance": 500, "currency": "USD"}')

curl -X PUT localhost:8080/bank-accounts/credits/$ID \
  -H 'Content-Type: application/json' -d '{"creditAmount": 150, "currency": "USD"}'
curl -X PUT localhost:8080/bank-accounts/debits/$ID \
  -H 'Content-Type: application/json' -d '{"debitAmount": 1000, "currency": "USD"}'

curl localhost:8080/bank-accounts/$ID/events   # the five events
curl localhost:8085/bank-accounts/$ID          # the row in the read model
```

The last command answers:

```json
{"id": "34c80a28-…", "accountBalance": -350.0, "currency": "USD", "status": "HOLD", "lastSequenceNumber": 4}
```

`docker compose up -d` without a service name also starts Axon Server, which nothing uses by default. PostgreSQL, equally optional, has its own file: `docker compose -f docker-compose.postgres.yml up -d --wait`.

---

<a id="api-reference"></a>
<a id="api-reference-command-service--port-8080"></a>
## 9. 📚 <a name="h-09-api-reference"><img src="images/icons/heading/README/09-api-reference.svg" height="36" align="middle" alt="API Reference"></a>

All paths start with `/bank-accounts`. `insomnia-collection.json` contains the same requests; after creating an account, put its id into the environment variable `account_id`.

**Command service, port 8080**

<img src="images/tables/README/api-reference.webp" width="700" alt="Table: API Reference (POST /, PUT /credits/{id}, PUT /debits/{id}, GET /{id}/events, GET /{id}/activity, POST /replay, GET /status)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: API Reference -->
| Request | Body | Purpose |
|---|---|---|
| `POST /` | `{"startingBalance": 500, "currency": "USD"}` | Create an account; answers with its id |
| `PUT /credits/{id}` | `{"creditAmount": 150, "currency": "USD"}` | Credit money |
| `PUT /debits/{id}` | `{"debitAmount": 100, "currency": "USD"}` | Debit money |
| `GET /{id}/events` | | All stored events of the account |
| `GET /{id}/activity` | | Number of events, from the replayable projection |
| `POST /replay` | | Rebuild that projection |
| `GET /status` | | Position of its tracking processor |

</details>

**Query service, port 8085**

<img src="images/tables/README/request-purpose.webp" width="700" alt="Table: Request, Purpose (GET /{id}, GET /{id}/details, GET /scatter/{id}, GET /notify/credit/{id}, GET /notify/debit/{id})">

<details><summary>Table as text (to search, copy and use the links)</summary>

| Request | Purpose |
|---|---|
| `GET /{id}` | Read the account from the table |
| `GET /{id}/details` | The same through a point-to-point query |
| `GET /scatter/{id}` | Scatter-gather query |
| `GET /notify/credit/{id}` | Stream (SSE) of the account after each credit |
| `GET /notify/debit/{id}` | The same for debits |

</details>

**Saga service, port 8082**

<img src="images/tables/README/request-body-purpose.webp" width="700" alt="Table: Request, Body, Purpose (POST /)">

<details><summary>Table as text (to search, copy and use the links)</summary>

| Request | Body | Purpose |
|---|---|---|
| `POST /` | `{"startingBalance": 1000, "currency": "EUR"}` | Create an account and start the saga |

</details>

The command and query services report errors as `ProblemDetail` (RFC 9457): 400 for an invalid request, 404 for an unknown account. For an unexpected error, the answer is a 500 without details; those are only in the log.

---

<a id="tests"></a>
<a id="testing-saga-rollback"></a>
## 10. 🧪 <a name="h-10-tests"><img src="images/icons/heading/README/10-tests.svg" height="36" align="middle" alt="Tests"></a>

```bash
mvn verify
```

There are 55 tests. Only 3 of them need Docker, for a RabbitMQ container, and they are skipped without it.

- **Aggregates (19):** [`AggregateTestFixture`][AggregateTestFixture] works in the terms of event sourcing: *given* these events, *when* this command arrives, *expect* these events. It also checks that fields are only changed by event sourcing handlers.
- **Saga (11):** [`SagaTestFixture`][SagaTestFixture] publishes events and checks which commands the saga sends. One command type at a time can be made to fail, and events are sent twice.
- **Projection (5):** each event with a mocked repository.
- **Whole services (20):** the command service over HTTP, the query service with its queries and streams, the saga with its real event store and saga store, and the way through RabbitMQ.

To see only the saga, with its rollback:

```bash
mvn test -pl axon-saga-service -am -Dtest='AccountManagementSagaOrchestratorTest,SagaServiceIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false
```

`ChequeBookAggregate` also has a switch, `private boolean failure = false`. With `true`, every cheque book fails. It becomes useful once the saga's processes are connected.

---

<a id="monitoring"></a>
## 11. 📈 <a name="h-11-monitoring"><img src="images/icons/heading/README/11-monitoring.svg" height="36" align="middle" alt="Monitoring"></a>

Every service publishes its metrics at `/actuator/prometheus`. Prometheus and Grafana start with:

```bash
docker compose --profile monitoring up -d
```

<img src="images/tables/README/monitoring.webp" width="700" alt="Table: Monitoring (Prometheus, Grafana, RabbitMQ, Axon Server (optional))">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Monitoring -->
| Tool | URL |
|---|---|
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin / admin) |
| RabbitMQ | http://localhost:15672 (guest / guest) |
| Axon Server (optional) | http://localhost:8024 |

</details>

Only `health`, `info`, `metrics` and `prometheus` are open, because the endpoints have no login. Endpoints such as `env` or `heapdump` would give away secrets.

<a id="logs-in-splunk"></a>
### <span style="color:hsl(100,80%,45%)">Logs in Splunk</span>

Every application writes its log to the console as text, and as JSON to its own file in the folder `logs`, for example `logs/axon-cheque-book-service.log`. Splunk can collect these files and make them searchable. The code doesn't know about Splunk.

Splunk starts only when you accept its [General Terms](https://www.splunk.com/en_us/legal/splunk-general-terms.html). If you do, copy `.env.example` to `.env` and remove the `#` before the two settings. Then:

```bash
docker compose up -d splunk        # the first start takes a minute or two
docker compose rm -sfv splunk      # stop it and delete what it has collected
```

Open http://localhost:8000 (`admin` / `observability`), choose "Search & Reporting" and search for `index=services`, or for one application with `index=services service=axon-cheque-book-service`. `index=services level=ERROR` shows only the errors.

Splunk reads the folder `logs` of this repo. `mvn spring-boot:run` always writes there; in all other cases, start the applications in the main folder of the repo, or set `LOG_DIR`. All `learning-*` projects use port 8000 for Splunk, so run it for one project at a time. [learning-observability](https://github.com/himnay/learning-observability#9-logs-in-splunk) explains how it works, and how it is done in production.

---

<a id="versions-and-patterns"></a>
<a id="ecosystem-status"></a>
## 12. 🧰 <a name="h-12-versions-and-patterns"><img src="images/icons/heading/README/12-versions-and-patterns.svg" height="36" align="middle" alt="Versions and Patterns"></a>

### <span style="color:hsl(20,80%,58%)">Versions (as of 2026)</span>

<img src="images/tables/README/versions-as-of-2026.webp" width="700" alt="Table: Versions (as of 2026) (Java, Spring Boot, Axon Framework, Axon AMQP extension, RabbitMQ, Testcontainers, Axon Server, PostgreSQL (optional))">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Versions (as of 2026) -->
| Technology | Version |
|---|---|
| Java | 27 |
| Spring Boot | 4.1.2 |
| Axon Framework | 4.13.2, through `axon-bom` 4.13.3 |
| Axon AMQP extension | 4.12.0 |
| RabbitMQ | 4.3 |
| Testcontainers | 2.0.5 |
| Axon Server, PostgreSQL (optional) | 2026.1.4, 17 |

</details>

Axon 5 is out, but its core has no sagas, no deadline manager and no scatter-gather, and there is no AMQP extension for it. [MIGRATION-AXON5.md](MIGRATION-AXON5.md) has the details, and also explains the problems Axon 4 had on Spring Boot 4, such as the two Jackson versions side by side.

### <span style="color:hsl(80,80%,50%)">Design patterns in the code</span>

The comments in the code mark where a classic pattern (GoF, "Gang of Four") appears:

<img src="images/tables/README/design-patterns-in-the-code.webp" width="700" alt="Table: Design patterns in the code (Command, Observer, Chain of Responsibility, Strategy, Factory Method, Builder)">

<details><summary>Table as text (to search, copy and use the links)</summary>

<!-- title: Design patterns in the code -->
| Pattern | Where |
|---|---|
| Command | The command classes: a request turned into an object that can be sent and handled elsewhere |
| Observer | Event handlers and subscription queries react to events without the sender knowing them |
| Chain of Responsibility | A command passes through gateway, bus and interceptors to its handler |
| Strategy | Exchangeable parts: the snapshot trigger, and tracking or subscribing processors |
| Factory Method | [`SpringPrototypeAggregateFactory`][SpringPrototypeAggregateFactory] creates the empty aggregate before its events are run |
| Builder | Lombok's [`@Builder`][Builder] on the saga's commands |

</details>

### <span style="color:hsl(300,70%,60%)">Further reading</span>

[Axon Framework](https://www.axoniq.io/axon-framework) · [Source code](https://github.com/AxonIQ/AxonFramework) · [Baeldung guide](https://www.baeldung.com/axon-cqrs-event-sourcing)

[AggregateLifecycle]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/command/AggregateLifecycle.java
[AggregateTestFixture]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/test/src/main/java/org/axonframework/test/aggregate/AggregateTestFixture.java
[Builder]: https://github.com/projectlombok/lombok/blob/v1.18.48/src/core/lombok/Builder.java
[CommandHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/commandhandling/CommandHandler.java
[CreationPolicy]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/command/CreationPolicy.java
[DbSchedulerDeadlineManager]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/deadline/dbscheduler/DbSchedulerDeadlineManager.java
[EventHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/eventhandling/EventHandler.java
[EventSourcingHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/eventsourcing/src/main/java/org/axonframework/eventsourcing/EventSourcingHandler.java
[JobRunrDeadlineManager]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/deadline/jobrunr/JobRunrDeadlineManager.java
[QuartzDeadlineManager]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/deadline/quartz/QuartzDeadlineManager.java
[QueryHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/queryhandling/QueryHandler.java
[ResetHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/eventhandling/ResetHandler.java
[SagaEventHandler]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/saga/SagaEventHandler.java
[SagaLifecycle]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/saga/SagaLifecycle.java
[SagaTestFixture]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/test/src/main/java/org/axonframework/test/saga/SagaTestFixture.java
[SequenceNumber]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/eventhandling/SequenceNumber.java
[SimpleDeadlineManager]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/deadline/SimpleDeadlineManager.java
[SpringAMQPMessageSource]: https://github.com/AxonFramework/extension-amqp/blob/axon-amqp-4.12.0/amqp/src/main/java/org/axonframework/extensions/amqp/eventhandling/spring/SpringAMQPMessageSource.java
[SpringAMQPPublisher]: https://github.com/AxonFramework/extension-amqp/blob/axon-amqp-4.12.0/amqp/src/main/java/org/axonframework/extensions/amqp/eventhandling/spring/SpringAMQPPublisher.java
[SpringPrototypeAggregateFactory]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/spring/src/main/java/org/axonframework/spring/eventsourcing/SpringPrototypeAggregateFactory.java
[StartSaga]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/saga/StartSaga.java
[TargetAggregateIdentifier]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/modelling/src/main/java/org/axonframework/modelling/command/TargetAggregateIdentifier.java
[TrackingEventProcessor]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/eventhandling/TrackingEventProcessor.java
[WeakReferenceCache]: https://github.com/AxonIQ/AxonFramework/blob/axon-4.13.2/messaging/src/main/java/org/axonframework/common/caching/WeakReferenceCache.java
