-- Task 4: reconciliation between the manifest (ingest_manifest) and the vector database (vector_store).
-- Read-only. Prints every drift line, then a summary; "drift = 0" means both agree.
--
-- PowerShell, from the project root:
--   Get-Content scripts\reconcile.sql | docker compose exec -T pgvector psql -U rag -d ragdb
-- (use your POSTGRES_USER / POSTGRES_DB from .env if they differ)

CREATE TEMP VIEW reconcile_drift AS
WITH v AS (
    SELECT metadata->>'doc_id' AS doc_id,
           MIN(metadata->>'source') AS source,
           COUNT(*) AS chunks,
           COUNT(DISTINCT metadata->>'checksum') AS checksums, MIN(metadata->>'checksum') AS checksum,
           COUNT(DISTINCT metadata->>'version') AS versions, MAX(metadata->>'version') AS version,
           COUNT(DISTINCT metadata->>'embedding_model') AS models, MIN(metadata->>'embedding_model') AS model
    FROM vector_store
    WHERE metadata->>'doc_id' IS NOT NULL
    GROUP BY 1),
dims AS (
    SELECT atttypmod AS d FROM pg_attribute
    WHERE attrelid = 'vector_store'::regclass AND attname = 'embedding'),
j AS (
    SELECT COALESCE(m.doc_id, v.doc_id) AS doc_id, COALESCE(m.source, v.source) AS source,
           m.doc_id AS m_doc, v.doc_id AS v_doc, m.checksum AS m_checksum, m.version AS m_version,
           m.embedding_model AS m_model, m.embedding_dimensions AS m_dims, m.chunk_count AS m_chunks,
           v.chunks, v.checksums, v.checksum, v.versions, v.version, v.models, v.model
    FROM ingest_manifest m FULL OUTER JOIN v ON v.doc_id = m.doc_id)
SELECT doc_id, source, 'MISSING_IN_VECTOR_STORE' AS problem, m_chunks || ' chunks' AS manifest, '0 chunks' AS vector_store
FROM j WHERE v_doc IS NULL
UNION ALL
SELECT doc_id, source, 'MISSING_IN_MANIFEST', 'no entry', chunks || ' chunks' FROM j WHERE m_doc IS NULL
UNION ALL
SELECT doc_id, source, 'CHUNK_COUNT', m_chunks::text, chunks::text
FROM j WHERE m_doc IS NOT NULL AND v_doc IS NOT NULL AND m_chunks <> chunks
UNION ALL
SELECT doc_id, source, 'CHECKSUM', m_checksum, CASE WHEN checksums > 1 THEN checksums || ' different values' ELSE checksum END
FROM j WHERE m_doc IS NOT NULL AND v_doc IS NOT NULL AND (checksums > 1 OR m_checksum <> checksum)
UNION ALL
SELECT doc_id, source, 'VERSION', m_version::text, CASE WHEN versions > 1 THEN versions || ' different values' ELSE version END
FROM j WHERE m_doc IS NOT NULL AND v_doc IS NOT NULL AND (versions > 1 OR m_version::text <> version)
UNION ALL
SELECT doc_id, source, 'EMBEDDING_MODEL', m_model, CASE WHEN models > 1 THEN models || ' different values' ELSE model END
FROM j WHERE m_doc IS NOT NULL AND v_doc IS NOT NULL AND (models > 1 OR m_model IS DISTINCT FROM model)
UNION ALL
SELECT doc_id, source, 'EMBEDDING_DIMENSIONS', m_dims::text, (SELECT d FROM dims)::text
FROM j WHERE m_doc IS NOT NULL AND v_doc IS NOT NULL AND m_dims <> (SELECT d FROM dims)
UNION ALL
SELECT NULL, NULL, 'NO_DOC_ID', '-', COUNT(*) || ' chunks without doc_id'
FROM vector_store WHERE metadata->>'doc_id' IS NULL HAVING COUNT(*) > 0;

\echo '== Manifest'
SELECT doc_id, source, version, left(checksum, 12) AS checksum, embedding_model, embedding_dimensions AS dims,
       chunk_count, ingested_at, indexed_at
FROM ingest_manifest ORDER BY source;

\echo '== Drift (no rows = no drift)'
SELECT * FROM reconcile_drift ORDER BY source, problem;

\echo '== Summary'
SELECT (SELECT COUNT(*) FROM ingest_manifest) AS documents_in_manifest,
       (SELECT COUNT(DISTINCT metadata->>'doc_id') FROM vector_store) AS documents_in_vector_store,
       (SELECT COUNT(*) FROM vector_store) AS vectors,
       (SELECT COUNT(*) FROM reconcile_drift) AS drift,
       CASE WHEN (SELECT COUNT(*) FROM reconcile_drift) = 0 THEN 'OK: zero drift' ELSE 'DRIFT FOUND' END AS result;
