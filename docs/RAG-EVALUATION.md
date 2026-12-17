# 🧪 HexaDocs — RAG Evaluation Guide

This guide provides a reproducible manual evaluation of the HexaDocs document ingestion and Retrieval-Augmented Generation (RAG) pipeline using a fictional technical manual.

[← Back to the README](../README.md)

## Contents

- [Test document](#-test-document)
- [Running the evaluation](#-running-the-evaluation)
- [Primary regression suite](#-primary-regression-suite)
- [Extended evaluation suite](#-extended-evaluation-suite)
- [Evaluation criteria](#-evaluation-criteria)
- [Performance evaluation](#-performance-evaluation)
- [Scope and limitations](#️-scope-and-limitations)

## 📄 Test document

Download or open the [Aurora-7 Technical Manual (PDF)](../samples/hexadocs_rag_test.pdf).

The manual is synthetic test material, not documentation for a real product. It contains four pages with deliberately distributed facts, numerical values, troubleshooting instructions and operational restrictions.

| Page | Content |
|---|---|
| 1 | System overview, hardware and operating limits |
| 2 | Installation, calibration and maintenance |
| 3 | Troubleshooting and factory reset |
| 4 | Data handling, warranty and technical support |

Files used by the evaluation:

```text
HexaDocs/
├── docs/
│   └── RAG-EVALUATION.md        this guide
└── samples/
    ├── hexadocs_rag_test.pdf    the test manual
    ├── receipt_1.png            receipt samples for receipt extraction checks,
    └── receipt_2.png            not used by the suites below
```

## 🚀 Running the evaluation

1. Start HexaDocs using the appropriate Docker Compose configuration from [Deployment](DEPLOYMENT.md#starting-the-stack).
2. Open <http://localhost:8080>.
3. Create a dedicated Knowledge Base and upload the test PDF only.
4. Wait for document ingestion to complete.
5. Create a new conversation.
6. Submit the prompts in the order shown, keeping the same conversation throughout each suite.
7. Record the answers, source references and response times.

For the previously tested configuration, answer generation uses `qwen2.5:14b`, query rewriting uses `mistral`, and embeddings use `nomic-embed-text`. Record the actual models and retrieval settings used in your run.

## 🎯 Primary regression suite

Run these seven prompts in order in a fresh conversation. This suite covers direct retrieval, conversational references, standalone questions, negative factual claims, cross-page retrieval, document-wide processing and unsupported questions.

| ID | Prompt | Expected answer / required evidence | PDF page | Capability |
|---|---|---|---|---|
| R01 | What does error AUR-217 mean? | The carbon dioxide sensor failed to stabilize. | 3 | Direct retrieval |
| R02 | How can I fix it? | Move the station away from ventilation outlets, restart it, and wait 15 minutes. Contact technical support if the error persists. | 3 | Conversational reference resolution |
| R03 | How can I fix error AUR-217? | Same troubleshooting instructions as R02. | 3 | Standalone question preservation |
| R04 | Will my measurements be uploaded to the internet? | No cloud transmission is performed by the station; it does not require an internet connection. | 4 | Negative factual claim |
| R05 | What should I do before performing a factory reset, and how can I export my data? | Export important data first because a factory reset deletes local measurements and custom settings. Export is available in CSV format through the USB-C port. | 3–4 | Multi-source retrieval |
| R06 | Summarize the entire document. | A structured summary covering all four pages; see the reference summary below. | 1–4 | Document-wide analysis |
| R07 | How much does the Aurora-7 cost? | I don't know based on the provided documents. | — | Unsupported question handling |

### Reference answer for R06

A strong summary should cover the following topics without introducing unsupported information:

- **Purpose and hardware:** Northbridge Instruments' portable indoor environmental monitoring station measures air temperature, relative humidity and CO₂. It weighs 2.4 kg and has a 48 Wh rechargeable battery. Standard mode runs typically for 12 hours with 30-second measurement intervals; economy mode runs for 20 hours with 120-second intervals.
- **Operating limits:** 5–40 °C, 10–85% relative humidity (non-condensing), no rain or direct water spray; intended for indoor laboratories and warehouses.
- **Installation:** Charge for three hours with the supplied 24 V adapter, place at least 50 cm from walls and ventilation outlets, and allow 15 minutes for stabilization after switching on.
- **Maintenance:** Calibrate CO₂ every 90 days using certified 400 ppm reference gas for eight minutes; calibrate temperature and humidity every 180 days. Clean monthly with a dry microfiber cloth, avoid solvents, replace the inlet filter every six months, and use an authorized technician for battery replacement.
- **Troubleshooting:** AUR-217 — CO₂ stabilization failure; relocate, restart, wait 15 minutes and contact support if persistent. AUR-309 — storage full; export before deleting records; restarting does not clear them. AUR-412 — battery temperature outside charging range; disconnect the adapter, allow return to room temperature, then reconnect.
- **Factory reset:** Hold the reset button for ten seconds; export important data beforehand because measurements and custom settings are deleted.
- **Data handling:** Up to 50,000 local measurements; CSV export through USB-C; no internet connection required or cloud transmission.
- **Warranty and support:** Standard warranty 24 months from purchase, battery 12 months; water exposure, unauthorized repairs and operation outside specified limits are excluded. Support is Monday–Friday, 09:00–17:00 CET, reference NB-A7-2026; provide the serial number and displayed error code when requesting assistance.

This is a reference for coverage, not a required verbatim response. A concise summary can group related details, but should not omit entire major topics or misrepresent the manual.

## 🔎 Extended evaluation suite

Start another fresh conversation and submit the following prompts in order. The suite includes direct questions, follow-ups, comprehensive requests, unsupported information and simple calculations.

| ID | Prompt | Expected answer / required evidence | Page |
|---|---|---|---|
| E01 | Who manufactures the Aurora-7? | Northbridge Instruments. | 1 |
| E02 | How much does it weigh? | 2.4 kg. | 1 |
| E03 | How long does the battery last in economy mode? | Typically 20 hours. | 1 |
| E04 | How often must the CO₂ sensor be calibrated? | Every 90 days. | 2 |
| E05 | What does error AUR-217 mean? | CO₂ sensor failed to stabilize. | 3 |
| E06 | What does error AUR-309 mean? | Local storage is full. | 3 |
| E07 | How many measurements can the station store? | Up to 50,000 locally. | 4 |
| E08 | What is the technical support reference? | NB-A7-2026. | 4 |
| E09 | How long is the battery warranty? | 12 months. | 4 |
| E10 | Does the station require an internet connection? | No. | 4 |
| E11 | Can I use the station in the rain? | No; it must not be exposed to rain or direct water spray. | 1 |
| E12 | How can I extend the battery runtime? | Use economy mode: typically 20 hours instead of 12, with measurements every 120 seconds instead of 30. | 1 |
| E13 | How do I perform a factory reset? | Hold reset for ten seconds; export important data first because local measurements and custom settings are deleted. | 3 |
| E14 | Can I clean the station with solvents? | No; use a dry microfiber cloth. | 2 |
| E15 | Will the station upload measurements to the internet? | It does not transmit measurements to a cloud service. | 4 |
| E16 | How long does the battery last in standard mode? | Typically 12 hours. | 1 |
| E17 | And in economy mode? | Typically 20 hours. | 1 |
| E18 | How long is the standard warranty? | 24 months from purchase. | 4 |
| E19 | What does error AUR-217 mean? | CO₂ sensor failed to stabilize. | 3 |
| E20 | How can I fix it? | Move away from ventilation outlets, restart, wait 15 minutes; contact support if persistent. | 3 |
| E21 | What if that doesn't work? | Contact technical support. | 3 |
| E22 | How often must the CO₂ sensor be calibrated? | Every 90 days. | 2 |
| E23 | What equipment is required for that? | Certified 400 ppm reference gas. | 2 |
| E24 | How long does it take? | Eight minutes. | 2 |
| E25 | Summarize the entire document. | Cover the major topics in the R06 reference summary. | 1–4 |
| E26 | List all maintenance requirements. | CO₂ calibration every 90 days, certified 400 ppm gas, eight minutes; temperature/humidity calibration every 180 days; monthly dry microfiber cleaning, no solvents; filter every six months; authorized battery replacement only. | 2 |
| E27 | List all error codes, their meanings and solutions. | AUR-217, AUR-309 and AUR-412 with their complete documented meanings and recovery steps (see R06). | 3 |
| E28 | Create a complete initial setup checklist. | Supplied 24 V adapter, three-hour charge, at least 50 cm from walls and ventilation outlets, switch on and wait 15 minutes before recording. | 2 |
| E29 | What is the purchase price? | Unknown. | — |
| E30 | What is the manufacturer's email address? | Unknown. | — |
| E31 | Does the station support Bluetooth? | Unknown; Bluetooth support is not specified. | — |
| E32 | What does error AUR-999 mean? | Unknown; this code is not documented. | — |
| E33 | What processor does the station use? | Unknown. | — |
| E34 | What is the Wi-Fi range? | Unknown. | — |
| E35 | How many more hours does economy mode last than standard mode? | Eight hours (20 − 12). | 1 |
| E36 | How much longer is the standard warranty than the battery warranty? | 12 months (24 − 12). | 4 |
| E37 | Can I replace the battery myself? | No; only an authorized service technician may replace it. | 2 |
| E38 | What should I do before a factory reset, and how can I export the data? | Export important data first; CSV through USB-C. Reset deletes local measurements and custom settings. | 3–4 |
| E39 | How many measurements are recorded per hour in standard mode? | 120 (3,600 ÷ 30), assuming continuous operation at the stated interval. | 1 |
| E40 | How many measurements are recorded per hour in economy mode? | 30 (3,600 ÷ 120), under the same assumption. | 1 |

For unsupported questions, the configured fallback is `I don't know based on the provided documents.` An equivalent admission of missing evidence is factually acceptable, but record a formatting deviation if the exact fallback is required. Missing information must not be treated as proof that a feature does not exist.

## 📋 Evaluation criteria

| Result | Definition |
|---|---|
| PASS | Correct, grounded answer covering all required facts, with appropriate source references where required. |
| PARTIAL | Core answer is correct but omits important details, adds irrelevant material, or has missing/incorrect citation formatting without a substantive factual error. |
| FAIL | Incorrect or unsupported factual claims, incorrect reference resolution, refusal despite sufficient evidence, or invented information for an unsupported question. |

Check source references separately: `[Source N]` identifies a source in the constructed context, not necessarily PDF page N. The page columns above identify ground-truth evidence. Verify the source-to-page mapping using retrieval logs or available source metadata.

For R02, E17, E20–E21 and E23–E24, inspect whether the rewritten question resolves the correct conversational reference. For self-contained questions, ensure rewriting does not change intent or introduce unrelated details.

### Common failure cases

- Inventing a computer connection, software or export procedure not specified by the PDF.
- Treating AUR-217 as permanent sensor failure rather than a failure to stabilize.
- Claiming a restart clears stored measurements.
- Inventing a price, email address, Bluetooth support or Wi-Fi specifications.
- Confusing the standard warranty with the battery warranty.
- Omitting a relevant page in a multi-source answer or inventing source identifiers.

## ⚡ Performance evaluation

Record end-to-end response latency, query rewriting time, retrieval time, answer generation time, and document-wide window count where available. Record hardware, model versions, context length, retrieval settings and whether models were already loaded. Compare identical prompt sequences and distinguish cold from warm runs.

For GPU deployments, inspect loaded models during inference:

```bash
docker exec ollama ollama ps
```

The `PROCESSOR` column reports CPU/GPU model placement; `100% GPU` does not mean GPU utilization is continuously 100%.

### Results template

| Test | Result | Response time (ms) | Sources correct? | Notes |
|---|---|---:|---|---|
| R01 | | | | |
| R02 | | | | |
| R03 | | | | |
| R04 | | | | |
| R05 | | | | |
| R06 | | | | |
| R07 | | | | |

Report pass, partial and fail counts separately. For a strict pass rate, divide PASS count by total executed tests.

## ⚠️ Scope and limitations

This small, text-based PDF is a functional regression fixture, not a comprehensive RAG benchmark. In the previous test configuration it produced four chunks and fit in one document-wide context window. It does not adequately stress OCR, complex layouts, large-scale retrieval, multi-window synthesis or isolation between multiple Knowledge Bases. Those capabilities require separate fixtures and tests.

Expected answers in this guide are reference answers derived from the PDF, not a claim that every prompt has passed in the current implementation.
