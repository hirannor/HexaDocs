# 🐳 HexaDocs — Deployment

How to run HexaDocs with Docker Compose on CPU, NVIDIA or AMD hardware, what the stack consists of, which data survives which lifecycle command, and how to check GPU acceleration.

[← Back to the README](../README.md)

## Contents

- [Prerequisites](#prerequisites)
- [Services](#services)
- [Compose configurations](#compose-configurations)
- [Starting the stack](#starting-the-stack)
- [Verifying GPU acceleration](#verifying-gpu-acceleration)
- [Model memory and performance](#model-memory-and-performance)
- [Volumes](#volumes)
- [Stopping and lifecycle commands](#stopping-and-lifecycle-commands)
- [Limitations](#limitations)

Running the application from the IDE instead is described in [Development](DEVELOPMENT.md). Settings are in [Configuration](CONFIGURATION.md).

## Prerequisites

- Docker Engine or Docker Desktop with Docker Compose v2
- Enough RAM and disk space for the local AI models
- Optionally, a compatible GPU and drivers for hardware acceleration

GPU acceleration is recommended for larger local language models but not required. OpenAI inference needs no local GPU. Hardware requirements depend on the selected models, the context length and the available resources.

Before the first start, copy `.env.example` to `.env` and adjust it. `POSTGRES_PASSWORD` must be set, and with OpenAI also `OPENAI_API_KEY` ([AI provider profiles](CONFIGURATION.md#ai-provider-profiles)).

## Services

`docker-compose.yaml` starts:

| Service | Image | Host ports | Purpose |
|---|---|---|---|
| `app` | built from the `Dockerfile` (Ubuntu 26.04, Java 25, Tesseract 5.5 with `eng` and `hun` data) | `8080` | HexaDocs. Starts after Postgres and RabbitMQ are healthy and `ollama-init` has finished |
| `postgres` | `paradedb/paradedb:latest` (PostgreSQL with pgvector and `pg_search`) | `${POSTGRES_PORT:-5342}` → 5432 | Database, vector store, BM25 index and transactional outbox |
| `rabbitmq` | `rabbitmq:3-management` | `${RABBITMQ_PORT:-5672}` → 5672, `15672` (management UI) | Message broker |
| `ollama` | `ollama/ollama:latest` (container name `ollama`) | `11434` | Local model inference and embeddings |
| `ollama-init` | `curlimages/curl:latest` | – | Pulls every distinct Ollama model the configuration needs, then exits. Skips the download when neither provider is `ollama`, and fails on an unknown provider |

The stack includes Ollama even when both providers are OpenAI.

## Compose configurations

| Configuration | Purpose |
|---|---|
| `docker-compose.yaml` | Base configuration with CPU inference |
| `docker-compose.nvidia.yaml` | NVIDIA GPU acceleration |
| `docker-compose.amd.yaml` | AMD GPU acceleration on native Linux |
| `docker-compose.amd-wsl.yaml` | AMD GPU acceleration under Windows with WSL2 |

The GPU files only change the `ollama` service and extend the base configuration; never start them on their own.

A plain `docker compose up -d` uses only `docker-compose.yaml`, so on a machine that normally runs a GPU overlay it recreates `ollama` on the CPU image. To make the selection permanent for one machine, set Compose's own `COMPOSE_FILE` variable in the git-ignored `.env` next to `docker-compose.yaml`. It is a Compose setting rather than an application setting, so it belongs in neither `.env.example` nor `docs/CONFIGURATION.md`. For example, on Windows with WSL2:

```text
COMPOSE_FILE=docker-compose.yaml;docker-compose.amd-wsl.yaml
```

The separator is `;` on Windows and `:` elsewhere (`COMPOSE_PATH_SEPARATOR` overrides it). Plain `docker compose` commands then use both files, and an explicit `-f` replaces the variable. Check the selection with `docker compose config --images` (it should list `ollama/ollama:rocm` for the AMD overlays), and preview a change with `docker compose up -d --dry-run`. Don't print the full `docker compose config`, it contains secrets.

## Starting the stack

### CPU

```bash
docker compose up -d
```

No GPU-specific configuration is required. CPU inference can be much slower with larger language models.

### NVIDIA GPU

Requires a compatible NVIDIA GPU, drivers, and a GPU-enabled Docker environment. The overlay reserves all NVIDIA GPUs for Ollama.

```bash
docker compose -f docker-compose.yaml -f docker-compose.nvidia.yaml up -d
```

### AMD GPU on native Linux

Uses the ROCm-enabled Ollama image (`ollama/ollama:rocm`) and exposes `/dev/kfd` and `/dev/dri` to the container. A compatible AMD GPU and a ROCm-capable host are required.

```bash
docker compose -f docker-compose.yaml -f docker-compose.amd.yaml up -d
```

### AMD GPU on Windows with WSL2

Uses the ROCm-enabled Ollama image with WSL2 GPU passthrough (`/dev/dxg`) and installs the AMD ROCDXG runtime inside the Ollama container on first start.

```bash
docker compose -f docker-compose.yaml -f docker-compose.amd-wsl.yaml up -d
```

Requirements:

- Windows with WSL2 enabled
- Docker Desktop using the WSL2 backend
- A compatible AMD GPU and graphics drivers
- Internet access during the first start

No separate native Ollama installation or Ubuntu distribution is required. The first start takes longer because the runtime and its dependencies are downloaded.

> **Compatibility note:** AMD GPU acceleration through Docker Desktop and WSL2 is an experimental configuration. Compatibility may vary with the GPU, graphics driver, WSL version and Ollama image.

Successfully tested with:

- Windows 11
- Docker Desktop with WSL2
- AMD Radeon RX 9070 XT (16 GB)
- ROCm 7.2
- `gfx1201` architecture

Once the stack is up, open <http://localhost:8080> ([typical workflow](../README.md#typical-workflow)).

## Verifying GPU acceleration

Inspect the Ollama logs after startup:

```bash
docker logs ollama
```

Ask a question through HexaDocs, then check the loaded models:

```bash
docker exec ollama ollama ps
```

The `PROCESSOR` column shows whether a model runs on the CPU, the GPU or both. For continuous monitoring in PowerShell:

```powershell
while ($true) {
    Clear-Host
    docker exec ollama ollama ps
    Start-Sleep -Seconds 1
}
```

## Model memory and performance

GPU acceleration does not guarantee that several models stay resident in VRAM. On the tested RX 9070 XT, Qwen 2.5 14B used about 9.7 GiB, Mistral 7B 5.2 GiB and Nomic 0.31 GiB. With an 8192-token chat context (`OLLAMA_CONTEXT_LENGTH`), switching between the two chat models caused repeated evictions and expensive reloads.

A single chat model for every chat task (answers, query rewriting, document classification, receipt extraction) is recommended on such hardware. Actual memory use depends on quantization, context length, runtime and other GPU allocations. The `100% GPU` indicator describes model placement, not inference throughput or model-loading latency.

## Volumes

| Volume | Mounted by | Contents |
|---|---|---|
| `paradedb_data` | `postgres` (`/var/lib/postgresql`) | All database data: documents, page texts, ingestion jobs, receipts, knowledge bases, conversations and their memory, vectors, the BM25 index, and pending outbox events |
| `documents_data` | `app` (`DOCUMENT_STORAGE_PATH`, default `/storage/documents`) | Uploaded files |
| `ollama_data` | `ollama` (`/root/.ollama`) | Downloaded models |
| `rabbitmq_data` | `rabbitmq` (`/var/lib/rabbitmq`) | Broker data: queues, queued and dead-lettered messages. The service has the fixed host name `rabbitmq`, so the node name stays `rabbit@rabbitmq` across recreation. See [Event Delivery](EVENT-DELIVERY.md#rabbitmq-message-persistence-and-container-lifecycle) |
| `hexadocs_postgres_data` | none | Left over from an earlier Compose file, not used by the current stack. It is not declared any more and can be removed with `docker volume rm` |

Compose prefixes volume names with the project name (`hexadocs_paradedb_data` for a checkout in a `HexaDocs` directory). The application's log files (`/app/logs`) are inside the `app` container and not on a volume.

## Stopping and lifecycle commands

Use the same `-f` files you started with:

```bash
docker compose down
```

What each command keeps:

| Command | Containers | Named volumes | RabbitMQ data | App log files |
|---|---|---|---|---|
| `docker compose restart`, `stop` + `start` | Kept | Kept | Kept (same node) | Kept |
| `docker compose up -d` after a configuration or image change, `up -d --force-recreate` | Recreated | Kept | Kept (same node name, same volume) | Lost |
| `docker compose down`, then `up -d` | Removed and created again | Kept | Kept | Lost |
| `docker compose down -v` | Removed | **Removed** | Removed | Lost |

The RabbitMQ behaviour, including what was verified, is described in [Event Delivery](EVENT-DELIVERY.md#rabbitmq-message-persistence-and-container-lifecycle). Pending outbox events are stored in PostgreSQL and survive everything except `down -v`. A stack that ran before the `rabbitmq_data` volume existed has its broker data in an anonymous volume: migrate it first ([steps](EVENT-DELIVERY.md#migrating-rabbitmq-data-from-an-anonymous-volume)).

> **Warning:** `docker compose down -v` removes the named volumes and permanently deletes uploaded documents, all database records (including vectors and receipts), queued and dead-lettered RabbitMQ messages and downloaded models.

## Limitations

- AMD GPU acceleration under WSL2 depends on hardware and runtime compatibility.
- Large local models need significant RAM or GPU memory; several models can trigger eviction and reloading.
- Log files are lost when the `app` container is recreated.
