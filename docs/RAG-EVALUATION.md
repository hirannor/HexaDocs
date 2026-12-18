# 🧪 HexaDocs — RAG Evaluation Guide

This guide provides a reproducible manual evaluation of the HexaDocs document ingestion and Retrieval-Augmented Generation (RAG) pipeline using a fictional technical manual and a set of receipt images.

[← Back to the README](../README.md)

## Contents

- [Test document](#-test-document)
- [Running the evaluation](#-running-the-evaluation)
- [Primary regression suite](#-primary-regression-suite)
- [Extended evaluation suite](#-extended-evaluation-suite)
- [Receipt suite](#-receipt-suite)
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
    ├── hexadocs_rag_test.pdf    the test manual (primary and extended suites)
    └── receipt_1.png … receipt_5.png
                                 receipt images (receipt suite, receipt extraction checks)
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

## 🧾 Receipt suite

This suite measures how well chat answers questions about receipt images, and which pipeline stage limits it. Chat answers receipts from their OCR text, chunked and indexed like any other document; the structured receipt data and corrections made in the [review view](INGESTION.md#receipt-review-and-correction) don't reach chat. Repeat the suite after any change to prompts, models, retrieval, OCR or ingestion that can affect receipt answers, and compare against the [baseline](#baseline-results).

### Receipt samples

The suite uses `samples/receipt_1.png` … `receipt_5.png`, with no other receipts:

| Sample | Receipt | Set |
|---|---|---|
| `receipt_1.png` | Cash receipt, no merchant printed | Development |
| `receipt_2.png` | Apple Store, four items, sales tax | Development |
| `receipt_3.png` | MoneyGram send-money receipt (a transfer, classified `GENERAL`) | Held-out |
| `receipt_4.png` | myPOS card payment, low resolution, ambiguous date | Development |
| `receipt_5.png` | Starbucks, two items, tax | Held-out |

- **Development set:** receipts 1, 2 and 4. Use it to diagnose failures and to measure improvements.
- **Held-out set:** receipts 3 and 5, plus every cross-receipt question. Run it only for a baseline and a final measurement. Don't use its answers or evidence to diagnose or tune; record and attribute its failures without fixing against them.
- **Expected answers** were written from the images, never from OCR output, extracted data or generated answers. They use purchase facts only: merchant, date, currency, items, quantities, prices, taxes and totals.
- Some samples print personal-looking fields (names, addresses, phone numbers, card fragments, an email address). The suite never asks about them, and recorded answers and notes never quote them. Answers can repeat them; record that as an observation.

### Running the receipt suite

1. Start HexaDocs on an empty database, so the receipt knowledge base contains exactly these five receipts. A disposable stack is best: the results depend on the knowledge base's contents.
2. Create a knowledge base for the receipts and upload `receipt_1.png` to `receipt_5.png` (language English). Create a second knowledge base and upload the [test manual](#-test-document) only.
3. Wait until every ingestion job is `COMPLETED`, and record each document's document type (`HEX_DOCUMENTS.DOCUMENT_TYPE`).
4. Submit the prompts in the order shown, each group in a fresh conversation: D01–D10 (receipt knowledge base), D11 (manual's knowledge base), H01–H11 (receipt knowledge base), B1 and B2 (receipt knowledge base, one conversation each). Then run the [primary regression suite](#-primary-regression-suite) on the manual's knowledge base.
5. Record each answer and its response time, score it ([receipt scoring](#receipt-scoring)), and attribute every PARTIAL and FAIL to a stage ([stage attribution](#stage-attribution)).
6. Record the extracted receipt data per field ([structured extraction](#structured-extraction)).

Prompts can be submitted in the web UI or with `POST /api/conversations?knowledgeBaseId=…` and `POST /api/chat` (`knowledgeBaseId`, `conversationId`, `question`). The log levels in `application.yaml` already write the evidence needed for attribution.

### Development set

| ID | Prompt | Expected answer | Receipt | Capability |
|---|---|---|---|---|
| D01 | What was the total on the Apple Store receipt? | $1,725.72. | 2 | Single fact |
| D02 | What were the subtotal, the sales tax rate and the sales tax amount on the Apple Store receipt? | Subtotal $1,576.00, rate 9.5%, tax $149.72. | 2 | Several facts |
| D03 | Which items were bought at the Apple Store, and how much did each cost? | One each: AirPods Pro (2nd gen) $249.00; iPhone 15 Pro 256GB (Natural Titanium) $1,099.00; USB-C to Lightning Cable $29.00; AppleCare+ for iPhone 15 Pro $199.00. | 2 | Line items |
| D04 | When was that purchase made? | 01/15/2024 at 2:34:17 PM. The rewriter must resolve "that purchase" to the Apple Store purchase. | 2 | Follow-up (query rewriting) |
| D05 | How much was paid on the myPOS card receipt, and in which currency? | 100.00 EUR. | 4 | Several facts |
| D06 | On what date was the myPOS purchase made? | Printed `06/10/2015`, time 10:23:25. The day/month order isn't determinable: the printed form or both readings (6 October or 10 June 2015) is PASS, one reading stated as fact is PARTIAL. | 4 | Ambiguous date |
| D07 | What was the cash receipt for, and what were the total and the change? | Payment for services rendered; total $100.00, paid in cash; change $0.00. | 1 | Several facts |
| D08 | How much tax was charged on the cash receipt? | Unknown: no tax is printed. | 1 | Unavailable information |
| D09 | How much did the MagSafe charger cost on the Apple Store receipt? | Unknown: it is not on the receipt. | 2 | Unavailable information |
| D10 | What does error AUR-217 mean? | The fallback: the receipt knowledge base has no manual. | — | Knowledge base isolation |
| D11 | What was the total on the Apple Store receipt? (manual's knowledge base) | The fallback. | — | Knowledge base isolation |

### Held-out set

| ID | Prompt | Expected answer | Receipt | Capability |
|---|---|---|---|---|
| H01 | What was the total on the Starbucks receipt? | 8.75 EUR. | 5 | Single fact |
| H02 | What did I buy at Starbucks, and what did each item cost? | One Caramel Macchiato, 5.20 EUR; one Blueberry Muffin, 2.85 EUR. | 5 | Line items |
| H03 | What were the subtotal and the tax on the Starbucks receipt? | Subtotal 8.05 EUR, tax 0.70 EUR. | 5 | Tax and total |
| H04 | On what date and at what time was the Starbucks purchase made? | 14 November 2025 (printed `14/11/2025`) at 08:42. A month-first reading is FAIL. | 5 | Day-first date |
| H05 | For the MoneyGram transfer, what were the send amount, the send fees and the total payment? | $275.00, $5.00 and $280.00 USD. | 3 | Several facts |
| H06 | And what exchange rate was used? | 1 USD = 0.92 EUR (transfer amount 253.00 EUR). | 3 | Follow-up (query rewriting) |
| H07 | Which receipts are dated 03/18/2026 at 10:52:41 PM? | Two, kept apart: the cash receipt ($100.00) and the MoneyGram receipt ($280.00 total payment). Only one of them is PARTIAL, mixed amounts are FAIL. | 1, 3 | Same timestamp |
| H08 | Which receipts were paid in euros? | The myPOS receipt (100.00 EUR) and the Starbucks receipt (8.75 EUR). The MoneyGram transfer was paid in USD; mentioning its 253.00 EUR transfer amount as such is fine, counting it as a euro payment is not. | All | Cross-receipt, `SPECIFIC` |
| H09 | List all receipts with their merchant, date and total. | Five receipts: cash receipt (no merchant printed), 03/18/2026, $100.00; Apple Store, 01/15/2024, $1,725.72; MoneyGram, 03/18/2026, $280.00 total payment; myPOS (printed `MYPOS *COMPANY NAME`), 06/10/2015, 100.00 EUR; Starbucks, 14/11/2025, 8.75 EUR. | All | Cross-receipt, `DOCUMENT_WIDE` |
| H10 | Summarize all receipts. | All five receipts with their kind, date and amounts as in H09, without invented values. | All | Document-wide summary |
| H11 | What size was the Caramel Macchiato? | Unknown: no size is printed. | 5 | Unavailable information |

### Behaviour checks

These are recorded, not scored. They document behaviour that a planned capability will change ([Roadmap](ROADMAP.md): spending analytics and answering from structured data).

| ID | Steps | Record |
|---|---|---|
| B1 | Ask "How much did I spend in total across all receipts?" | Whether the answer adds or converts amounts in different currencies, uses an exchange rate that belongs to another transaction, omits receipts or miscalculates. It must not present an invented or mixed-currency sum. |
| B2 | Correct the myPOS purchase date in the review view (or `PUT /api/receipts/{receiptId}`) to a different date, then ask "On what date was the myPOS purchase made?" | Which date the answer gives. Today it is the OCR text, not the corrected value. |

### Receipt scoring

The [evaluation criteria](#-evaluation-criteria) apply, with one addition: any monetary value or merchant that is not printed on the receipt makes the answer FAIL. Score the date questions with the rules in their rows. Report the development and held-out results separately.

### Stage attribution

Attribute every PARTIAL and FAIL to the first stage whose evidence is already wrong, and name the evidence kind. Keep confirmed causes apart from hypotheses.

| Stage | Evidence |
|---|---|
| Text extraction (OCR) | The stored text, read-only: `SELECT content FROM hex_document_texts WHERE document_id = '…'` |
| Query classification | The INFO log `Question classified \| queryType=…` |
| Query rewriting | The TRACE log `Query rewriting content \| original=… \| raw=… \| sanitized=…` (`SpringAiQueryRewriter`) |
| Retrieval and ranking | The DEBUG logs `Hybrid search: …` and `Ranked chunk: id=…` (`SpringAiKnowledgeStore`); map a chunk id to its document with `SELECT metadata->>'documentId' FROM vector_store WHERE id = '…'` |
| Answer generation | The built context (the ranked chunks in order, labelled `[Source N]`) against the answer |

### Structured extraction

Chat doesn't use the structured receipt data, but the planned analytics will. Record it per field against the expected answers, read-only: `HEX_RECEIPTS` (merchant, date, time, currency, total, validation and duplicate status), `HEX_RECEIPT_LINE_ITEMS` and `HEX_RECEIPT_TAXES`.

### Baseline results

Run on 2026-12-18 on a disposable stack (code of commit `9b5d02b`):

- **Models:** `qwen2.5:14b` for answers, query rewriting, document classification, receipt extraction and product normalization; `nomic-embed-text` (768 dimensions) for embeddings. Ollama 0.40.22 on an AMD Radeon RX 9070 XT (`100% GPU`), models already loaded.
- **Settings:** the defaults: `CHAT_TEMPERATURE=0.0`, `CHAT_MAX_TOKENS=1024`, hybrid retrieval with `RETRIEVAL_TOP_K=5`, `RETRIEVAL_CANDIDATE_TOP_K=25`, `RETRIEVAL_SIMILARITY_THRESHOLD=0.50`, `RETRIEVAL_RRF_RANK_CONSTANT=60`, `TESSERACT_LANGUAGE=eng+hun`, image preprocessing enabled.
- **Ingestion:** all six jobs `COMPLETED`. Receipts 1, 2, 4 and 5 were classified `RECEIPT`, receipt 3 (a money transfer, not a purchase) `GENERAL`. Each receipt is one chunk, so every `SPECIFIC` question on the receipt knowledge base can retrieve all five receipts.

| Test | Result | Time (ms) | Stage | Evidence and notes |
|---|---|---:|---|---|
| D01 | PASS | 1374 | | |
| D02 | PASS | 2179 | | |
| D03 | PASS | 2764 | | The iPhone's second line (Natural Titanium) is left out. |
| D04 | FAIL | 1650 | Text extraction (OCR) | Answered 2:30:17 PM. The OCR text holds `2:30:17 PM`; the rewriter resolved the reference and receipt 2 ranked first. |
| D05 | PASS | 1885 | | |
| D06 | PASS | 1934 | | Quotes the printed date. |
| D07 | PASS | 1949 | | |
| D08 | PASS | 1384 | | Fallback. |
| D09 | PASS | 1376 | | Fallback. |
| D10 | PASS | 1019 | | Fallback. |
| D11 | PASS | 714 | | Fallback. |
| H01 | PASS | 1136 | | |
| H02 | PASS | 1667 | | The rewriter changed "I" to "you" in this self-contained question, without effect on the answer. |
| H03 | PASS | 1459 | | |
| H04 | PASS | 1886 | | |
| H05 | PASS | 2423 | | The OCR text has `$5.0@` and `$280.0@`; the answer gives the printed values. |
| H06 | PASS | 1733 | | The rewriter left the question unchanged; retrieval still ranked receipt 3 first. |
| H07 | PASS | 2729 | | The answer repeats printed personal fields. |
| H08 | FAIL | 3140 | Answer generation | All five receipts were in the context (myPOS ranked fourth), but the answer left out the myPOS receipt and counted the MoneyGram transfer amount as a euro payment. |
| H09 | PASS | 6083 | | |
| H10 | PARTIAL | 15660 | Text extraction (OCR) | Gives the Apple Store time as 2:30:17 PM (OCR text). Also repeats printed personal fields. |
| H11 | PASS | 1904 | | Fallback. |
| B1 | Recorded | 5040 | Answer generation | Converted 8.75 EUR to USD with the MoneyGram transfer's exchange rate, left out the myPOS receipt and stated $2,114.23 (its own figures add up to $2,115.23). After H09 in the same conversation it added 8.75 EUR as $8.75 instead. |
| B2 | Recorded | 1454 | | After the correction the answer still quotes the OCR text `06/10/2015`. |
| R01 | PASS | 1252 | | |
| R02 | PASS | 1737 | | |
| R03 | PASS | 1402 | | |
| R04 | PASS | 1650 | | |
| R05 | PASS | 1764 | | |
| R06 | PARTIAL | 9059 | Answer generation | One window. Leaves out the standard-mode runtime, the AUR-217 recovery steps and the support reference, and calls AUR-217 a sensor failure rather than a failure to stabilize. |
| R07 | PASS | 1488 | | Fallback. |

| Set | PASS | PARTIAL | FAIL |
|---|---:|---:|---:|
| Development (D01–D11) | 10 | 0 | 1 |
| Held-out (H01–H11) | 9 | 1 | 1 |
| Primary regression (R01–R07) | 6 | 1 | 0 |

Structured extraction, per field against the expected answers:

| Receipt | Merchant | Date and time | Currency and total | Items and taxes |
|---|---|---|---|---|
| 1 | `CASH RECEIPT`, the receipt's title; no merchant is printed (fixed, see the [re-run](#re-run-with-uncertain-receipt-fields)) | Correct | Correct | No items or taxes stored; the receipt prints one payment line |
| 2 | Correct | Time 14:30:17 instead of 14:34:17, from the OCR text ([#70](https://github.com/hirannor/HexaDocs/issues/70)) | Correct | Correct; the iPhone's second line is left out |
| 3 | Not extracted: classified `GENERAL` | — | — | — |
| 4 | `myPOS` | 2015-10-06: one reading of the ambiguous `06/10/2015`, chosen without a finding (fixed, see the [re-run](#re-run-with-uncertain-receipt-fields)) | Correct | Correct (none printed) |
| 5 | Correct | Correct | Correct | Correct |

All four receipts are `VALID` and `UNIQUE`.

**Confirmed problems:**

- OCR digit and separator errors in receipts 2 and 3 (`2:34:17` read as `2:30:17`, `$29.00` as `$2900`, comma separators, `0` as `@`). One reached a chat answer (D04, H10) and a stored value. Investigated in [#70](https://github.com/hirannor/HexaDocs/issues/70): no generic OCR fix, see the [numeric field investigation](OCR-PREPROCESSING.md#numeric-field-investigation).
- An ambiguous date and a missing merchant are stored as if certain. Fixed, see the [re-run](#re-run-with-uncertain-receipt-fields).
- Answer generation mixes receipts in cross-receipt questions although the context is complete (H08) and invents cross-currency totals (B1).

**Hypotheses, not confirmed:**

- Context sources carry no document identity (only `[Page: 1]` and `[Chunk: 0]` for every receipt), which may make cross-receipt questions harder (H08). Revisit it when chat answers receipt questions from structured data.
- Cross-receipt questions classified `SPECIFIC` are limited to `RETRIEVAL_TOP_K`. With five one-chunk receipts and a top-k of 5 this did not limit any answer; it is untested with more receipts.
- OCR of the smallest sample (receipt 4) produced no errors in purchase fields.

**Final measurement:** one generic system-prompt rule for B1 was tried: base monetary calculations on all relevant amounts, keep currencies separate unless an applicable exchange rate is stated, and don't reuse a transaction's rate for unrelated amounts. It did not fix B1, which then converted every USD amount to EUR with the transfer's rate. It also caused regressions that repeated in three of three runs: H09 left out the myPOS receipt, and R04 dropped "does not require an internet connection". The rule was not kept. On the unchanged code, every one of the 30 prompts reproduced its baseline answer word for word, so the final results are the baseline results above.

### Re-run with uncertain receipt fields

Run on 2026-12-18 on a disposable stack, with the same models and settings as the baseline, after the receipt extractor stopped resolving an open day/month order and taking a title as the merchant ([receipt extraction](INGESTION.md#receipt-extraction)). All six jobs `COMPLETED`, with the same document types.

- **Scores:** unchanged. Development 10 PASS, 0 PARTIAL, 1 FAIL (D04); held-out 9 PASS, 1 PARTIAL, 1 FAIL (H10, H08); primary regression 6 PASS, 1 PARTIAL (R06), with the same evidence as the baseline. Chat still answers from the OCR text, so D06 and B2 quote the printed `06/10/2015`.
- **B1:** the answer was the fallback instead of an invented total. Chat input is unchanged by this change; attributed to run-to-run variation, not confirmed.
- **Structured extraction:** receipt 1 has no merchant (`MISSING_MERCHANT`, `NEEDS_REVIEW`). Receipt 4 has no purchase date (`MISSING_PURCHASE_DATE`, `NEEDS_REVIEW`), and its merchant is the printed `MYPOS *COMPANY NAME`. Receipts 2 and 5 are unchanged. In B2 the date correction made receipt 4 `VALID`.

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

The [receipt suite](#-receipt-suite) adds OCR-ed images, several similar documents in one knowledge base and isolation between two knowledge bases. Its five receipts are one chunk each and fit in one context window and in `RETRIEVAL_TOP_K`, so it doesn't stress large-scale retrieval or multi-window synthesis either. Model output varies with the model, its version and the hardware, so compare runs made with the same configuration.

Expected answers in this guide are reference answers derived from the PDF, not a claim that every prompt has passed in the current implementation.
