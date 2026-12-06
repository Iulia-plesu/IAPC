<#
  Task 4: reconciliation between the manifest and the vector database.
  Calls GET /ingest/manifest/reconcile through the gateway and prints the result.
  Exit code 0 = zero drift, 1 = drift found, 2 = the service could not be reached.

  Usage, from the project root:
    .\scripts\reconcile.ps1
    .\scripts\reconcile.ps1 -BaseUrl http://localhost:8080/ingest-static
  If PowerShell refuses to run scripts:
    powershell -ExecutionPolicy Bypass -File .\scripts\reconcile.ps1
#>
param([string]$BaseUrl = "http://localhost:8080/ingest-static")

try {
    $manifest = Invoke-RestMethod "$BaseUrl/ingest/manifest"
    $report = Invoke-RestMethod "$BaseUrl/ingest/manifest/reconcile"
} catch {
    Write-Host "Cannot reach $BaseUrl : $($_.Exception.Message)" -ForegroundColor Red
    exit 2
}

Write-Host "== Manifest"
$manifest | Select-Object docId, source, version,
    @{n = 'checksum'; e = { $_.checksum.Substring(0, 12) } },
    embeddingModel, embeddingDimensions, chunkCount, ingestedAt, indexedAt | Format-Table -AutoSize

Write-Host "Documents in manifest:     $($report.documentsInManifest)"
Write-Host "Documents in vector store: $($report.documentsInVectorStore)"
Write-Host "Vector dimensions:         $($report.vectorDimensions)"
Write-Host "Drift:                     $($report.driftCount)"

if ($report.ok) {
    Write-Host "OK: zero drift between manifest and vector database" -ForegroundColor Green
    exit 0
}
$report.drift | Format-Table docId, source, problem, manifest, vectorStore -AutoSize
Write-Host "DRIFT FOUND" -ForegroundColor Red
exit 1
