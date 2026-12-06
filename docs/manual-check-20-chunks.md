# Task 1: manual check of 20 random chunks

Run: 2026-12-06, `GET /ingest/sample?count=20` on the `ingest-static` service (default config: chunk size 800, overlap 100), against PostgreSQL 16 + pgvector 0.6.
Database state: the three sample PDFs ingested, then `sample-tables.pdf` updated to `docs/task2-demo/sample-tables-v2.pdf` (version 2). 21 chunks in total, so the 20 random chunks cover nearly all of them.
Embeddings came from a local stand-in for Ollama (deterministic vectors). Embeddings do not change the stored text, so this check is valid for the text; rerun it once with real Ollama before the demo.

Checked for each chunk: readable words, no broken or joined words, no stray symbols, tables keep their columns (`a | b | c`), two-column text is not interleaved, the chunk starts at a heading or a sentence, and the metadata is complete.

| # | source | page | chunk_index | version | chars | result |
|---|---|---|---|---|---|---|
| 1 | sample-policy.pdf | 1 | 0 | 1 | 29 | OK |
| 2 | sample-policy.pdf | 1 | 1 | 1 | 1536 | OK |
| 3 | sample-policy.pdf | 1 | 2 | 1 | 1505 | OK |
| 4 | sample-policy.pdf | 2 | 3 | 1 | 1530 | OK |
| 5 | sample-policy.pdf | 3 | 4 | 1 | 1506 | OK |
| 6 | sample-policy.pdf | 3 | 5 | 1 | 1525 | OK |
| 7 | sample-policy.pdf | 3 | 6 | 1 | 491 | OK |
| 8 | sample-tables.pdf | 1 | 0 | 2 | 45 | OK |
| 9 | sample-tables.pdf | 1 | 1 | 2 | 1095 | OK |
| 10 | sample-tables.pdf | 1 | 2 | 2 | 601 | OK |
| 11 | sample-tables.pdf | 2 | 3 | 2 | 913 | OK |
| 12 | sample-tables.pdf | 2 | 4 | 2 | 154 | OK |
| 13 | sample-two-columns.pdf | 1 | 0 | 1 | 1876 | OK |
| 14 | sample-two-columns.pdf | 1 | 1 | 1 | 1910 | OK |
| 15 | sample-two-columns.pdf | 1 | 2 | 1 | 881 | OK |
| 16 | sample-two-columns.pdf | 2 | 3 | 1 | 1028 | OK |
| 17 | sample-two-columns.pdf | 2 | 4 | 1 | 1898 | OK |
| 18 | sample-two-columns.pdf | 2 | 5 | 1 | 1807 | OK |
| 19 | sample-two-columns.pdf | 3 | 6 | 1 | 70 | OK |
| 20 | sample-two-columns.pdf | 3 | 7 | 1 | 1909 | OK |

Result: 20 of 20 chunks OK. Reviewer: ............ Date: ............

## Chunk texts

### 1. sample-policy.pdf, page 1, chunk 0

metadata: `{"page": 1, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 0, "embedding_model": "nomic-embed-text"}`

```
Sample Data Governance Policy
```

### 2. sample-policy.pdf, page 1, chunk 1

metadata: `{"page": 1, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "1. Introduction", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 1, "embedding_model": "nomic-embed-text"}`

```
1. Introduction
The governance procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The governance procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The governance procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The governance procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The governance procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The governance exceptions procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The governance exceptions procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The governance exceptions procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
```

### 3. sample-policy.pdf, page 1, chunk 2

metadata: `{"page": 1, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "2. Scope", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 2, "embedding_model": "nomic-embed-text"}`

```
2. Scope
The scoping procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The scoping procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The scoping procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The scoping procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The scoping procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The scoping exceptions procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The scoping exceptions procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The scoping exceptions procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
```

### 4. sample-policy.pdf, page 2, chunk 3

metadata: `{"page": 2, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "3. Data Retention", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 3, "embedding_model": "nomic-embed-text"}`

```
3. Data Retention
The retention procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The retention procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The retention procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The retention procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The retention procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The retention exceptions procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The retention exceptions procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The retention exceptions procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
```

### 5. sample-policy.pdf, page 3, chunk 4

metadata: `{"page": 3, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "4. Access Control", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 4, "embedding_model": "nomic-embed-text"}`

```
4. Access Control
The access procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The access procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The access procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The access procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The access procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The access exceptions procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The access exceptions procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The access exceptions procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
```

### 6. sample-policy.pdf, page 3, chunk 5

metadata: `{"page": 3, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "5. Incident Response", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 5, "embedding_model": "nomic-embed-text"}`

```
5. Incident Response
The incident procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The incident procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The incident procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The incident procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The incident procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The incident exceptions procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The incident exceptions procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The incident exceptions procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
```

### 7. sample-policy.pdf, page 3, chunk 6

metadata: `{"page": 3, "doc_id": "doc-9d7dab399043ddf3", "source": "sample-policy.pdf", "section": "6. Audit and Review", "version": 1, "checksum": "5acfadfd13ec97eea95e478220ee5e44f753a2e928e612968b72684b60dc6450", "chunk_index": 6, "embedding_model": "nomic-embed-text"}`

```
6. Audit and Review
The audit procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The audit procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The audit procedure requires written approval from the compliance officer before any change is made (rule 3).
```

### 8. sample-tables.pdf, page 1, chunk 0

metadata: `{"page": 1, "doc_id": "doc-dc2087d85183ba30", "source": "sample-tables.pdf", "version": 2, "checksum": "76015f9e364ebc53f22dd28341c4536e795d3c474f6075c65ed6a96c2bda0d97", "chunk_index": 0, "embedding_model": "nomic-embed-text"}`

```
Sample Fee and Retention Schedule (version 2)
```

### 9. sample-tables.pdf, page 1, chunk 1

metadata: `{"page": 1, "doc_id": "doc-dc2087d85183ba30", "source": "sample-tables.pdf", "section": "1. Retention Schedule", "version": 2, "checksum": "76015f9e364ebc53f22dd28341c4536e795d3c474f6075c65ed6a96c2bda0d97", "chunk_index": 1, "embedding_model": "nomic-embed-text"}`

```
1. Retention Schedule
The schedule procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The schedule procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The schedule procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months.
Record type | Retention years | Owner | Cost per GB
Category 1 | 4 | Team A | $1.75
Category 2 | 5 | Team B | $3.50
Category 3 | 6 | Team C | $5.25
Category 4 | 7 | Team D | $7.00
Category 5 | 8 | Team E | $8.75
Category 6 | 9 | Team F | $10.50
Category 7 | 10 | Team G | $12.25
Category 8 | 11 | Team H | $14.00
Category 9 | 12 | Team I | $15.75
Category 10 | 13 | Team J | $17.50
Category 11 | 14 | Team K | $19.25
Category 12 | 15 | Team L | $21.00
Category 13 | 16 | Team M | $22.75
Category 14 | 17 | Team N | $24.50
```

### 10. sample-tables.pdf, page 1, chunk 2

metadata: `{"page": 1, "doc_id": "doc-dc2087d85183ba30", "source": "sample-tables.pdf", "section": "2. Regional Volumes", "version": 2, "checksum": "76015f9e364ebc53f22dd28341c4536e795d3c474f6075c65ed6a96c2bda0d97", "chunk_index": 2, "embedding_model": "nomic-embed-text"}`

```
2. Regional Volumes
The volume procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The volume procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months.
Region | Q1 | Q2 | Q3 | Q4
North | 110 | 220 | 330 | 440
South | 220 | 440 | 660 | 880
East | 330 | 660 | 990 | 1320
West | 440 | 880 | 1320 | 1760
Central | 550 | 1100 | 1650 | 2200
Islands | 660 | 1320 | 1980 | 2640
```

### 11. sample-tables.pdf, page 2, chunk 3

metadata: `{"page": 2, "doc_id": "doc-dc2087d85183ba30", "source": "sample-tables.pdf", "section": "3. Notes", "version": 2, "checksum": "76015f9e364ebc53f22dd28341c4536e795d3c474f6075c65ed6a96c2bda0d97", "chunk_index": 3, "embedding_model": "nomic-embed-text"}`

```
3. Notes
The notes procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The notes procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The notes procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The notes procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The notes procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months.
```

### 12. sample-tables.pdf, page 2, chunk 4

metadata: `{"page": 2, "doc_id": "doc-dc2087d85183ba30", "source": "sample-tables.pdf", "section": "4. Changes in Version 2", "version": 2, "checksum": "76015f9e364ebc53f22dd28341c4536e795d3c474f6075c65ed6a96c2bda0d97", "chunk_index": 4, "embedding_model": "nomic-embed-text"}`

```
4. Changes in Version 2
Fees per GB were raised for every category. Categories 13 and 14 and the Islands region were added. All other rules are unchanged.
```

### 13. sample-two-columns.pdf, page 1, chunk 0

metadata: `{"page": 1, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 1. Purpose", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 0, "embedding_model": "nomic-embed-text"}`

```
Article 1. Purpose
The purpose procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The purpose procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The purpose procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The purpose procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The purpose procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The purpose procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The purpose duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The purpose duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The purpose duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The purpose duties procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months.
```

### 14. sample-two-columns.pdf, page 1, chunk 1

metadata: `{"page": 1, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 2. Definitions", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 1, "embedding_model": "nomic-embed-text"}`

```
Article 2. Definitions
The definition procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The definition procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The definition procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The definition procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The definition procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The definition procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The definition duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The definition duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The definition duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The definition duties procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months.
```

### 15. sample-two-columns.pdf, page 1, chunk 2

metadata: `{"page": 1, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 3. Obligations", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 2, "embedding_model": "nomic-embed-text"}`

```
Article 3. Obligations
The obligation procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The obligation procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The obligation procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The obligation procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The obligation procedure requires written approval from the compliance officer before any change is made (rule 5).
```

### 16. sample-two-columns.pdf, page 2, chunk 3

metadata: `{"page": 2, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 3. Obligations", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 3, "embedding_model": "nomic-embed-text"}`

```
Records must be kept for at least 7 years and reviewed every 6 months. The obligation procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The obligation duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The obligation duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The obligation duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The obligation duties procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months.
```

### 17. sample-two-columns.pdf, page 2, chunk 4

metadata: `{"page": 2, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 4. Reporting", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 4, "embedding_model": "nomic-embed-text"}`

```
Article 4. Reporting
The reporting procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The reporting procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The reporting procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The reporting procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The reporting procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The reporting procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The reporting duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The reporting duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The reporting duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The reporting duties procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months.
```

### 18. sample-two-columns.pdf, page 2, chunk 5

metadata: `{"page": 2, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 5. Penalties", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 5, "embedding_model": "nomic-embed-text"}`

```
Article 5. Penalties
The penalty procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The penalty procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The penalty procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The penalty procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The penalty procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The penalty procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The penalty duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The penalty duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The penalty duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The penalty duties procedure requires written approval from the compliance officer before any change is made (rule 4).
```

### 19. sample-two-columns.pdf, page 3, chunk 6

metadata: `{"page": 3, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 5. Penalties", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 6, "embedding_model": "nomic-embed-text"}`

```
Records must be kept for at least 6 years and reviewed every 5 months.
```

### 20. sample-two-columns.pdf, page 3, chunk 7

metadata: `{"page": 3, "doc_id": "doc-333eaaa0c6a67bcd", "source": "sample-two-columns.pdf", "section": "Article 6. Transition", "version": 1, "checksum": "db3ff73c6ac41921661060d26acd6ade7494721a30b751245a9968ce52b81ab0", "chunk_index": 7, "embedding_model": "nomic-embed-text"}`

```
Article 6. Transition
The transition procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The transition procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The transition procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The transition procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months. The transition procedure requires written approval from the compliance officer before any change is made (rule 5). Records must be kept for at least 7 years and reviewed every 6 months. The transition procedure requires written approval from the compliance officer before any change is made (rule 6). Records must be kept for at least 8 years and reviewed every 7 months. The transition duties procedure requires written approval from the compliance officer before any change is made (rule 1). Records must be kept for at least 3 years and reviewed every 2 months. The transition duties procedure requires written approval from the compliance officer before any change is made (rule 2). Records must be kept for at least 4 years and reviewed every 3 months. The transition duties procedure requires written approval from the compliance officer before any change is made (rule 3). Records must be kept for at least 5 years and reviewed every 4 months. The transition duties procedure requires written approval from the compliance officer before any change is made (rule 4). Records must be kept for at least 6 years and reviewed every 5 months.
```
