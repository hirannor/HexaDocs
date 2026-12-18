# 📨 HexaDocs — Event Delivery

How HexaDocs delivers its events reliably: the transactional outbox, routing, delivery guarantees, dead-lettering, RabbitMQ persistence and stalled job recovery, including the manual operating procedures.

[← Back to the README](../README.md)

## Contents

- [Overview](#overview)
- [Transactional outbox](#transactional-outbox)
- [Routing](#routing)
- [Delivery semantics and ordering](#delivery-semantics-and-ordering)
- [Transaction boundaries](#transaction-boundaries)
- [Dead-letter handling](#dead-letter-handling)
- [RabbitMQ message persistence and container lifecycle](#rabbitmq-message-persistence-and-container-lifecycle)
- [Migrating RabbitMQ data from an anonymous volume](#migrating-rabbitmq-data-from-an-anonymous-volume)
- [Queue migration for existing RabbitMQ data](#queue-migration-for-existing-rabbitmq-data)
- [Replaying dead-lettered messages (manual)](#replaying-dead-lettered-messages-manual)
- [Stalled job recovery](#stalled-job-recovery)
- [Limitations](#limitations)

## Overview

Application services publish messages through the `MessagePublisher` interface. The RabbitMQ messaging adapter sends them to one topic exchange (`messages.exchange`, routing key `messages`) and one durable queue (`messages.queue`). `RabbitMqMessageListener` consumes the queue and hands each message to Spring's `ApplicationEventPublisher`, which calls the `@EventListener` handlers of the next pipeline stage ([Ingestion](INGESTION.md#pipeline-overview)).

Ingestion events go through a PostgreSQL transactional outbox; knowledge-base and chat events are sent directly. No extra infrastructure is involved. Settings: [Configuration](CONFIGURATION.md#transactional-outbox).

## Transactional outbox

```mermaid
flowchart LR
    SERVICE[Application Service]
    HANDLERS[Ingestion Event Handlers]

    subgraph TX["One database transaction"]
        CHANGE[Business change]
        ROW[Outbox row]
    end

    subgraph Messaging["RabbitMQ Messaging Adapter"]
        PUBLISHER[RabbitMqMessagePublisher]
        RELAY[Scheduled Outbox Relay]
        CLEANUP[Outbox Cleanup]
        CONSUMER[Message Consumer]
        RECOVERER[Dead-Lettering Recoverer]
    end

    REPO[OutboxRepository]
    JPA[JPA Outbox Repository]
    RABBIT[RabbitMQ]
    DLQ[messages.dlx → messages.dlq]
    RECOVERY[Stalled Job Recovery]

    SERVICE --> CHANGE
    SERVICE -->|MessagePublisher| PUBLISHER
    PUBLISHER -->|ingestion events| REPO
    PUBLISHER -.->|KB and chat events, direct| RABBIT
    REPO --- JPA
    JPA --> ROW
    RELAY -->|claim due rows, SKIP LOCKED| REPO
    RELAY -->|publish, await confirm| RABBIT
    CLEANUP -->|delete published rows after retention| REPO
    RABBIT --> CONSUMER
    CONSUMER --> HANDLERS
    HANDLERS --> SERVICE
    CONSUMER -->|retries exhausted or unconvertible| RECOVERER
    RECOVERER -->|reject, no requeue| DLQ
    RECOVERY -->|stalled jobs: re-drive stage event or fail| SERVICE

    classDef core fill:#3b2d63,stroke:#a78bfa,color:#ffffff
    classDef outbound fill:#164e3e,stroke:#34d399,color:#ffffff
    classDef shared fill:#5b3a1e,stroke:#f59e0b,color:#ffffff
    classDef external fill:#334155,stroke:#94a3b8,color:#ffffff

    class SERVICE,HANDLERS,RECOVERY core
    class PUBLISHER,RELAY,CLEANUP,CONSUMER,RECOVERER,JPA outbound
    class REPO shared
    class CHANGE,ROW,RABBIT,DLQ external

    style TX fill:#1e293b,stroke:#94a3b8,color:#ffffff,stroke-dasharray: 5 5
    style Messaging fill:#142e26,stroke:#34d399,color:#ffffff
```

- **Components.**
  - `RabbitMqMessagePublisher` (the `MessagePublisher`), `OutboxRelay` and `OutboxCleanup` are in the RabbitMQ messaging adapter.
  - They depend only on the shared `OutboxRepository` interface in `infrastructure/messaging/outbox`.
  - The JPA persistence adapter implements it on `HEX_OUTBOX_MESSAGES`. It uses native PostgreSQL SQL for `INSERT … ON CONFLICT DO NOTHING` and `FOR UPDATE SKIP LOCKED`, dirty checking for status updates, and JPQL for the cleanup.
- **Write.** Publishing an ingestion event appends a row in the caller's database transaction, so the business change and its event commit or roll back together. Called without a transaction, the row is written in a short transaction of its own. Appending the same `MessageId` again with identical content is skipped without failing the caller's transaction. Different content under the same id is rejected as a bug.
- **Relay.** A scheduled poller claims due rows in insertion order with `SELECT … FOR UPDATE SKIP LOCKED` and sends them one at a time to the exchange (routing key `messages`) as persistent messages. It uses publisher confirms and mandatory returns.
  - A row is marked published only after a positive broker ack.
  - A nack, confirm timeout, unroutable return or connection failure keeps the row pending, records `ATTEMPTS` and `LAST_ERROR`, and schedules a retry with exponential backoff. Rows are never dropped.
- **Duration.** A relay batch holds its row locks and one database connection until every message in it has been sent and confirmed. That is up to about batch size × confirm timeout when the broker acknowledges slowly. A batch ends at its first failure.
- **Cleanup.** Published rows older than the retention are deleted. Pending rows are never deleted.
- **Uploads** do not depend on RabbitMQ. With the broker down, an upload still returns `202 Accepted` and its event waits in the outbox until the broker is back, including across application restarts.

## Routing

`RabbitMqMessagePublisher.OUTBOX_ROUTED` decides the route:

| Messages | Delivery |
|---|---|
| `DocumentRegistered`, `IngestionJobStarted`, `DocumentTextExtracted`, `DocumentTextExtractionFailed`, `DocumentClassified`, `DocumentClassificationFailed`, `DocumentProcessingFailed`, `ReceiptProcessingRequested`, `ReceiptExtracted`, `ReceiptExtractionFailed`, `DocumentVectorIndexed`, `DocumentVectorIndexingFailed` | Transactional outbox (12 event types) |
| `KnowledgeBaseCreated`, `AnswerGenerated` | Sent directly to RabbitMQ |

A new ingestion event type must be added to `OUTBOX_ROUTED`, and its package to the trusted packages in `RabbitMqMessagingConfiguration.messageConverter()`. A message whose type is not trusted is a poison message and is dead-lettered at once.

## Delivery semantics and ordering

- **At-least-once.** If the relay crashes, or its transaction fails after the broker ack but before the row is marked published, the message is sent again. The idempotent ingestion consumers absorb such duplicates: a redelivered event never creates a second job per document, re-runs a finished job or changes its final status, and re-indexing replaces a document's vectors (deterministic vector ids) and removes obsolete chunks. The AMQP `message-id` equals the event's `MessageId`, which is also the row's `MESSAGE_ID`.
- **Ordering.** Rows are polled in insertion order, but there is no strict global order:
  - a row that is backing off is overtaken by later rows
  - several application instances relay concurrently
  - transactions can commit out of sequence order

  The pipeline needs only per-job causal order. That holds because each stage event is produced only by consuming the previous one.

## Transaction boundaries

| Step | Transaction |
|---|---|
| Upload | One transaction: `HEX_DOCUMENTS` row, stored file (deleted on rollback) and `DocumentRegistered` |
| Job start | One transaction: `HEX_INGESTION_JOBS` row and `IngestionJobStarted` |
| Text extraction | Loading the file, PDF parsing, image preprocessing and OCR run outside any transaction. Then one short transaction writes the page texts (`HEX_DOCUMENT_TEXTS`), the job's text-extraction progress and `DocumentTextExtracted`. If it fails, all three roll back, and `DocumentTextExtractionFailed` is written afterwards in its own transaction. |
| Document classification | Loading the page texts and the chat model call run outside any transaction. Then one short transaction locks the job row and rechecks it: if the job is finished or already classified, the result is late or a duplicate and is discarded without changes or events. Otherwise it writes the document type, the job's classification progress and `DocumentClassified`. If it fails, all three roll back, and `DocumentClassificationFailed` is written afterwards in its own transaction. |
| Processing by document type | Reading the document and selecting the strategy write nothing, so they need no transaction. The strategy runs in the same consumer call. If selection fails, `DocumentProcessingFailed` is written in its own short transaction. The receipt strategy only writes `ReceiptProcessingRequested`, in its own short transaction. |
| Receipt extraction | The job is read first: a finished job is skipped, and a job whose receipt is already stored publishes `ReceiptExtracted` again, with the stored receipt's duplicate status, without a model call. Otherwise loading the page texts, reading the stored file for its content fingerprint and the chat model call run outside any transaction. Then one short transaction locks the job row and rechecks it: if the job is finished or its structured data is already stored, the result is discarded without changes or events. Otherwise it locks the knowledge base row (`HEX_KNOWLEDGE_BASES`, always after the job row), so result transactions of receipts in the same knowledge base run one after another, loads the earlier receipts that could be duplicates, records the [duplicate status](INGESTION.md#receipt-duplicate-detection), and writes the receipt rows, their validation and duplicate status, the job's progress and `ReceiptExtracted`. The receipt is validated beforehand, in memory, so validation adds no transaction or database call, and validation findings never fail the stage. If it fails, all of them roll back, and `ReceiptExtractionFailed` is written afterwards in its own transaction. |
| Vector indexing | Chunking, embedding and vector writes run outside any transaction. Re-indexing is idempotent (deterministic vector ids, obsolete chunks removed), so a crash before the event is stored simply re-runs indexing on redelivery. `DocumentVectorIndexed` / `DocumentVectorIndexingFailed` are written in their own short transaction. |
| Complete / fail | One transaction updating the job, loaded with a row lock |
| Stall recovery | One transaction per batch: claims stalled jobs with `FOR UPDATE SKIP LOCKED`, and for each job writes the recovery attempt (or the failure) together with the re-drive event |

## Dead-letter handling

`messages.queue` is declared with a dead-letter exchange. A message the application gives up on is rejected without requeueing, and the broker moves the **original message** to `messages.dlx` → `messages.dlq` (names configurable, see [Configuration](CONFIGURATION.md#messaging)). The broker keeps its properties and headers (AMQP `message-id` = `MessageId`, type header `__TypeId__`) and adds an `x-death` header with the reason and source queue.

| Failure | Handling |
|---|---|
| Processing failure (an exception escapes the event handler, e.g. the database is unreachable) | Retried by the listener: `messaging.rabbit.retry.max-attempts` attempts in all (3), 2 s → 10 s backoff. Then dead-lettered. |
| Poison message (body that is not valid JSON, type header missing or not in the trusted packages) | Not retried. Dead-lettered after the first attempt, never requeued in a loop. |

Pipeline-stage failures (OCR, classification, embedding, …) are not processing failures in this sense: the stage turns them into `…Failed` events, and the job ends as `FAILED`.

Each dead-lettered message is logged at `ERROR`, with the cause:

```text
Message dead-lettered | messageId=… | type=… | ingestionJobId=… | reason=…
```

`ingestionJobId` is read from the message body when it has one.

## RabbitMQ message persistence and container lifecycle

**What the application declares:**

- `messages.queue` and `messages.dlq` are durable queues; the exchanges are durable too.
- Outbox-relayed messages are published with delivery mode `PERSISTENT`. Direct messages (`KnowledgeBaseCreated`, `AnswerGenerated`) use Spring AMQP's default delivery mode, which is also persistent.

**What Docker Compose provides** (`docker-compose.yaml`):

- The `rabbitmq` service has a fixed `hostname: rabbitmq`, so the node name is always `rabbit@rabbitmq`. RabbitMQ keeps its data in a per-node directory, so a recreated container finds the data of its predecessor.
- The data directory `/var/lib/rabbitmq` is on the named volume `rabbitmq_data` (`hexadocs_rabbitmq_data` for a checkout in a `HexaDocs` directory, see [Deployment](DEPLOYMENT.md#volumes)).

Verified in a separate Compose project with a durable queue and a message in `messages.dlq` (RabbitMQ 3.13):

| Operation | Queues and messages |
|---|---|
| `docker compose restart`, `stop` + `start` | Kept |
| `docker compose up -d --force-recreate` (also any recreation caused by an image or configuration change) | Kept |
| `docker compose down` + `up -d` | Kept |
| `docker compose down -v` | Removed (the volume is deleted) |

Pending outbox rows are stored in PostgreSQL (`paradedb_data` volume) and are independent of the broker volume.

> **Warning:** a stack that ran before this setup keeps its queues and messages in an anonymous volume under another node name. The new container does not pick them up. Migrate them first: [Migrating RabbitMQ data from an anonymous volume](#migrating-rabbitmq-data-from-an-anonymous-volume).

## Migrating RabbitMQ data from an anonymous volume

Earlier Compose files mounted no named volume for `rabbitmq`. Docker attached an anonymous volume, and the node name was `rabbit@<container id>`. After switching to the current `docker-compose.yaml`, the new `rabbitmq` container starts with an empty `rabbitmq_data` volume and the node name `rabbit@rabbitmq`. The messages, notably those in `messages.dlq`, stay in the old volume. RabbitMQ 3.13 cannot rename a node (`rabbitmqctl rename_cluster_node` is a no-op), so a temporary broker on the old volume moves them over with a shovel. Do this once, **before** removing the old volume.

1. **Before** updating the Compose file, with the old stack still running, note the old volume and node, and stop the application:
   ```bash
   docker inspect hexadocs-rabbitmq-1 --format '{{range .Mounts}}{{if eq .Destination "/var/lib/rabbitmq"}}{{.Name}}{{end}}{{end}}'
   docker compose exec rabbitmq rabbitmqctl eval 'node().'
   docker compose stop app
   ```
   The first command prints the volume name (a 64-character id), the second the node (`rabbit@<container id>`). The container name depends on the Compose project; `docker compose ps` lists it.
2. Update to the current `docker-compose.yaml` and start the stack with `docker compose up -d`. Compose recreates `rabbitmq`, and the application declares `messages.queue` and `messages.dlq` with their current arguments. The old volume stays behind unused.
3. Start a temporary broker on the old volume. It needs the old node's host name (the `<container id>` of step 1) and the Compose network (`<project>_default`, for example `hexadocs_default`):
   ```bash
   docker run -d --name rabbitmq-old -h <container id> --network hexadocs_default \
     -v <old volume>:/var/lib/rabbitmq rabbitmq:3-management
   docker exec rabbitmq-old rabbitmqctl list_queues name messages
   docker exec rabbitmq-old rabbitmq-plugins enable rabbitmq_shovel
   ```
   Repeat the first command until the queue list appears (the broker takes a few seconds to start). It shows the messages that survived on the old node. Enable the plugin only after that.
4. For each queue that still holds messages (at least `messages.dlq`, and `messages.queue` if it is not empty), move them into the new broker. The shovel stops when the queue is empty (`src-delete-after`):
   ```bash
   docker exec rabbitmq-old rabbitmqctl set_parameter shovel drain-dlq \
     '{"src-protocol":"amqp091","src-uri":"amqp://","src-queue":"messages.dlq","dest-protocol":"amqp091","dest-uri":"amqp://<RABBITMQ_USER>:<RABBITMQ_PASSWORD>@rabbitmq","dest-queue":"messages.dlq","src-delete-after":"queue-length"}'
   ```
   For the main queue, use `messages.queue` as `src-queue` and `dest-queue`, and another parameter name. The ingestion consumers are idempotent, so moved events are processed normally.
5. Compare `docker compose exec rabbitmq rabbitmqctl list_queues name messages` (the new broker) with the list from step 3. Then remove the temporary broker and, once you no longer need it, the old volume (`docker rm -f rabbitmq-old`, `docker volume rm <old volume>`).

If you do not need the old messages, skip steps 3 to 5. A lost ingestion event is re-driven by [stall recovery](#stalled-job-recovery), but a dropped dead-lettered message can no longer be replayed.

Verified in a separate Compose project: two messages in `messages.dlq` on an old-style broker, drained with the shovel above into the new broker (the new `messages.dlq` held both messages afterwards, and the old one was empty).

## Queue migration for existing RabbitMQ data

RabbitMQ cannot add dead-letter arguments to an existing queue. If `messages.queue` was created by an older HexaDocs version, the listener refuses to start: the queue declaration fails with `PRECONDITION_FAILED - inequivalent arg 'x-dead-letter-exchange'`, and the container stops because mismatched queues are fatal. It never consumes silently without dead-lettering.

This applies only while the broker still holds that old queue: its data survives restarts and recreation ([above](#rabbitmq-message-persistence-and-container-lifecycle)), so an existing `rabbitmq_data` volume keeps it. A broker that starts with empty data, for example after `down -v` or the move from an [anonymous volume](#migrating-rabbitmq-data-from-an-anonymous-volume), has no old queue, and the application then declares it correctly. Run step 2 anyway: it shows whether the old queue is still there.

Recreate the queue once:

1. Stop the application.
2. Check that the queue holds no messages:
   ```bash
   docker compose exec rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged
   ```
   Both counts of `messages.queue` must be `0`. If not, don't purge or delete the queue: start the previous HexaDocs version until it has drained the queue, then repeat.
3. Delete the queue:
   ```bash
   docker compose exec rabbitmq rabbitmqctl delete_queue messages.queue
   ```
4. Start the application. It declares `messages.queue` with the dead-letter arguments, plus `messages.dlx` and `messages.dlq`.

Ingestion events that are still pending in the outbox are not affected: the relay keeps retrying them until the queue exists again.

## Replaying dead-lettered messages (manual)

Fix the cause first, otherwise the replayed message is dead-lettered again.

1. Inspect the messages in the management UI (<http://localhost:15672> → Queues → `messages.dlq` → Get messages), or check the log line above.
2. Enable the shovel plugins once (`docker compose exec rabbitmq rabbitmq-plugins enable rabbitmq_shovel rabbitmq_shovel_management`).
3. In the management UI, open `messages.dlq` → **Move messages**, and enter `messages.queue` as the destination. The shovel moves the messages with their properties and headers.

Replay is safe because the ingestion consumers are idempotent: an event for a finished job, or for a stage that already succeeded, is skipped. A replay does not reset a job that stall recovery has already failed. There is no UI or REST endpoint for dead-lettered messages.

## Stalled job recovery

A job can stall when its next event is dead-lettered or lost. Every job state change records `UPDATED_AT`. A scheduled recovery treats a `PENDING` or `RUNNING` job as **stalled** when `UPDATED_AT` is older than `INGESTION_STALL_THRESHOLD` ([settings](CONFIGURATION.md#stalled-job-recovery)).

- **Re-drive.** The job's current stage is re-driven by publishing that stage's existing input event again through the outbox:

  | Current stage | Derived from | Re-driven with |
  |---|---|---|
  | `JOB_START` | `PENDING` | The job is started (`IngestionJobStarted`) |
  | `TEXT_EXTRACTION` | `RUNNING`, text not extracted | `IngestionJobStarted` |
  | `DOCUMENT_CLASSIFICATION` | `RUNNING`, text extracted, document not classified | `DocumentTextExtracted` |
  | `VECTOR_INDEXING` | `RUNNING`, document classified (for a receipt this includes its extraction) | `DocumentClassified` |

  The `RECOVERY_ATTEMPTS` increment, `UPDATED_AT` and the outbox row are written in one transaction. The attempt counts as activity, so the job is re-driven again only after another full threshold without progress.
- **Failure.** A job that is still stalled after `INGESTION_RECOVERY_MAX_ATTEMPTS` re-drives becomes `FAILED` with `Ingestion stalled at stage <stage> after <n> recovery attempts`. No new events are introduced.
- **Concurrency.** Recovery claims jobs with `FOR UPDATE SKIP LOCKED`. It is safe with several application instances and never handles the same job twice at once. Pipeline state changes (text extracted, document classified, structured data stored, complete, fail) load the job with a row lock too. Each side therefore decides on the latest committed state, and a late original event or a re-driven one can never overwrite `COMPLETED` or `FAILED`. Together with the idempotent consumers, only one of them takes effect.
- **Untouched jobs.** Jobs within the threshold, and `COMPLETED` or `FAILED` jobs, are never changed.
- **Bounds.** Recovery publishes at most `INGESTION_RECOVERY_MAX_ATTEMPTS` events per job over the job's lifetime, then fails the job. During a long broker outage, re-drive rows wait in the outbox like any other event. Rows may stay pending even after their job has been failed, and are delivered and skipped once the broker is back. The number of recovery rows is bounded per job, not by the number of active jobs.

> **Limitations.** Stall detection only sees whether the job's state changed. It cannot tell a lost event from a slow but healthy stage:
> - A stage that takes longer than the threshold, including the time its event waits in the queue behind other documents, is re-driven while it is still running. Idempotency keeps the result correct, but the expensive work (OCR, the classification or extraction model call, embedding) can run again.
> - A healthy job that exceeds the threshold `INGESTION_RECOVERY_MAX_ATTEMPTS + 1` times in a row is failed prematurely, for example during a broker outage that lasts longer than about `(INGESTION_RECOVERY_MAX_ATTEMPTS + 1) × INGESTION_STALL_THRESHOLD`.
>
> Keep the threshold well above the longest normal stage duration, including queue wait, for your documents and hardware.

## Limitations

- Delivery is at-least-once; consumers rely on idempotency.
- Dead-lettered messages are replayed manually only. There is no UI or REST endpoint for them.
- Stall recovery cannot tell a slow, healthy stage from a lost event (see above). Receipt extraction has no recovery stage of its own and counts towards the `VECTOR_INDEXING` stage.
- RabbitMQ data, including `messages.dlq`, survives every container lifecycle operation except `docker compose down -v`, which deletes the `rabbitmq_data` volume. The broker is a single node without clustering or replication.
