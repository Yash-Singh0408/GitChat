"use client";

import Link from "next/link";
import { ArrowLeft, ExternalLink, Shield, Upload } from "lucide-react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";

import { AppShell } from "@/components/layout/app-shell";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Spinner } from "@/components/ui/spinner";
import { useRepository } from "@/hooks/use-repos";
import { api, type Citation, type Repository, type SecurityFinding, type SecurityScan } from "@/lib/api";

const levelLabel = {
  error: "Error",
  warning: "Warning",
  note: "Note",
  none: "None",
};

function sourceHref(repo: Repository, commitSha: string, citation: Citation) {
  const path = citation.filePath.split("/").map(encodeURIComponent).join("/");
  const anchor = citation.startLine
    ? `#L${citation.startLine}${citation.endLine && citation.endLine !== citation.startLine ? `-L${citation.endLine}` : ""}`
    : "";
  return `https://github.com/${encodeURIComponent(repo.owner)}/${encodeURIComponent(repo.name)}/blob/${commitSha}/${path}${anchor}`;
}

export function VulnerabilitiesDashboard({ repoId }: { repoId: string }) {
  const client = useQueryClient();
  const repository = useRepository(repoId);
  const [selectedScan, setSelectedScan] = useState<string>();
  const [commitSha, setCommitSha] = useState("");
  const [file, setFile] = useState<File>();
  const [formError, setFormError] = useState("");
  const indexedSha = repository.data?.indexStatus === "READY" ? repository.data.indexedCommitSha : null;

  const scansKey = ["security-scans", repoId];
  const scans = useQuery({
    queryKey: scansKey,
    queryFn: () => api.listSecurityScans(repoId),
    enabled: repository.isSuccess,
    refetchInterval: (query) => query.state.data?.some((item) => item.status === "RUNNING") ? 2000 : false,
  });
  const activeScanId = selectedScan ?? scans.data?.[0]?.id;
  const scan = useQuery({
    queryKey: [...scansKey, activeScanId],
    queryFn: () => api.getSecurityScan(repoId, activeScanId!),
    enabled: Boolean(activeScanId),
    refetchInterval: (query) => query.state.data?.summary.status === "RUNNING" ? 2000 : false,
  });
  const detail = scan.data;
  const running = scans.data?.find((item) => item.status === "RUNNING");

  function selectNewScan(summary: SecurityScan) {
    client.setQueryData<SecurityScan[]>(scansKey, (current) =>
      [summary, ...(current ?? []).filter((item) => item.id !== summary.id)].slice(0, 20)
    );
    setSelectedScan(summary.id);
    void client.invalidateQueries({ queryKey: scansKey, exact: true });
  }

  const run = useMutation({
    mutationFn: (sha: string) => api.runSecurityScan(repoId, sha),
    onSuccess: selectNewScan,
  });
  const upload = useMutation({
    mutationFn: async ({ report, sha }: { report: File; sha: string }) =>
      api.importSecurityScan(repoId, sha, await report.text()),
    onSuccess: (detail) => {
      client.setQueryData([...scansKey, detail.summary.id], detail);
      selectNewScan(detail.summary);
    },
  });

  function importReport(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file || file.size > 1_000_000) {
      setFormError("Choose a SARIF file of 1 MB or less.");
      return;
    }
    setFormError("");
    upload.mutate({ report: file, sha: commitSha.trim() });
  }

  return (
    <AppShell hideHeader>
      <main className="mx-auto w-full max-w-6xl space-y-6 px-4 py-8 sm:px-8">
        <Button variant="ghost" size="sm" render={<Link href="/dashboard" />}>
          <ArrowLeft data-icon="inline-start" /> Repositories
        </Button>
        <header className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <p className="text-sm text-muted-foreground">{repository.data?.fullName}</p>
            <h1 className="flex items-center gap-2 text-2xl font-semibold">
              <Shield className="size-5" aria-hidden="true" /> Vulnerabilities
            </h1>
          </div>
          {repository.data && (
            <nav aria-label="Repository views" className="flex gap-2">
              <Button variant="outline" size="sm" render={<Link href={`/dashboard/tree/${repoId}`} />}>Tree</Button>
              <Button variant="outline" size="sm" render={<Link href={`/chat/${repoId}`} />}>Chat</Button>
            </nav>
          )}
        </header>
        {repository.isPending && <p role="status">Loading repository…</p>}
        {repository.error && <p role="alert" className="text-destructive">{repository.error.message}</p>}
        {repository.data && (
          <>
            <section className="space-y-3 rounded-xl border bg-card p-5">
              <div className="flex flex-wrap items-center justify-between gap-4">
                <div className="min-w-0 space-y-1">
                  <h2 className="font-semibold">Security scan</h2>
                  {indexedSha ? (
                    <p className="text-sm text-muted-foreground">
                      Indexed commit <code className="break-all text-xs text-foreground">{indexedSha}</code>
                    </p>
                  ) : (
                    <p className="text-sm text-muted-foreground">
                      {repository.data.indexStatus === "INDEXING"
                        ? "Wait for indexing to finish."
                        : "Index the repository from Chat to scan its commit."}
                    </p>
                  )}
                </div>
                <Button disabled={!indexedSha || run.isPending || Boolean(running)}
                  onClick={() => indexedSha && run.mutate(indexedSha)}>
                  {run.isPending || running ? <Spinner data-icon="inline-start" /> : <Shield data-icon="inline-start" />}
                  {run.isPending ? "Starting…" : running ? "Scanning…" : "Run security scan"}
                </Button>
              </div>
              {running && <p role="status" className="text-sm text-muted-foreground">Scanning commit {running.commitSha.slice(0, 12)} with Semgrep…</p>}
              {run.error && <p role="alert" className="text-sm text-destructive">{run.error.message}</p>}
            </section>
            <details className="rounded-xl border bg-card p-5">
              <summary className="cursor-pointer text-sm font-medium">Import an existing SARIF report</summary>
              <form onSubmit={importReport} className="mt-4 space-y-4">
                <p className="text-sm text-muted-foreground">
                  Upload a SARIF 2.1.0 report with repository-relative file paths and line numbers.
                </p>
                {indexedSha && (
                  <Button type="button" variant="outline" size="sm" onClick={() => setCommitSha(indexedSha)}>
                    Use indexed SHA
                  </Button>
                )}
                <div className="grid items-end gap-3 md:grid-cols-[1fr_1fr_auto]">
                  <label className="space-y-1 text-sm">
                    <span>Scanned commit SHA</span>
                    <Input required pattern="[0-9a-fA-F]{40}" value={commitSha} onChange={(event) => setCommitSha(event.target.value)} className="font-mono" />
                  </label>
                  <label className="space-y-1 text-sm">
                    <span>SARIF report</span>
                    <Input required type="file" accept=".sarif,.json,application/json" onChange={(event) => setFile(event.target.files?.[0])} />
                  </label>
                  <Button type="submit" disabled={upload.isPending}>
                    <Upload data-icon="inline-start" /> {upload.isPending ? "Importing…" : "Import"}
                  </Button>
                </div>
                {(formError || upload.error) && (
                  <p role="alert" className="text-sm text-destructive">{formError || upload.error?.message}</p>
                )}
              </form>
            </details>

            {scans.isPending && <p role="status">Loading scans…</p>}
            {scans.error && <p role="alert" className="text-destructive">{scans.error.message}</p>}
            {scans.data?.length === 0 && <p className="text-sm text-muted-foreground">No security scans yet.</p>}
            {!!scans.data?.length && (
              <label className="block space-y-1 text-sm">
                <span>Scan history</span>
                <select
                  className="block w-full max-w-xl rounded-md border bg-background px-3 py-2"
                  value={activeScanId}
                  onChange={(event) => setSelectedScan(event.target.value)}
                >
                  {scans.data.map((item) => (
                    <option key={item.id} value={item.id}>
                      {item.commitSha.slice(0, 12)} · {new Date(item.createdAt).toLocaleString()} · {
                        item.status === "COMPLETED" ? `${item.findingCount} findings`
                          : item.status === "RUNNING" ? "Scanning" : "Failed"
                      }
                    </option>
                  ))}
                </select>
              </label>
            )}
            {activeScanId && scan.isPending && <p role="status">Loading findings…</p>}
            {scan.error && <p role="alert" className="text-destructive">{scan.error.message}</p>}
            {detail?.summary.status === "FAILED" && (
              <p role="alert" className="text-sm text-destructive">{detail.summary.errorMessage}</p>
            )}
            {detail?.summary.status === "COMPLETED" && (
              <section className="space-y-3">
                <div className="flex flex-wrap items-center gap-3">
                  <h2 className="font-semibold">Findings ({detail.summary.findingCount})</h2>
                  <code className="break-all text-xs text-muted-foreground">{detail.summary.commitSha}</code>
                </div>
                {detail.summary.skippedCount > 0 && (
                  <p className="text-sm text-muted-foreground">
                    Skipped {detail.summary.skippedCount} results due to unsupported locations or the result limit.
                  </p>
                )}
                {detail.findings.length === 0 && (
                  <p className="text-sm text-muted-foreground">
                    {detail.summary.skippedCount ? "None of the reported findings could be displayed." : "No findings reported for this commit."}
                  </p>
                )}
                {detail.findings.map((finding) => (
                  <FindingItem key={`${detail.summary.id}:${finding.id}`}
                    repo={repository.data} scan={detail.summary} finding={finding} />
                ))}
              </section>
            )}
          </>
        )}
      </main>
    </AppShell>
  );
}

function FindingItem({ repo, scan, finding }: { repo: Repository; scan: SecurityScan; finding: SecurityFinding }) {
  const review = useMutation({
    mutationFn: () => api.reviewSecurityFinding(repo.id, scan.id, finding.id),
  });
  const location = {
    filePath: finding.path,
    startLine: finding.line,
    endLine: finding.endLine,
    language: null,
  };
  return (
    <details className="rounded-xl border bg-card p-4">
      <summary className="cursor-pointer font-medium">
        <Badge variant={finding.level === "error" ? "destructive" : "secondary"} className="mr-2">
          {levelLabel[finding.level]}
        </Badge>
        <span className="break-all">{finding.path}:{finding.line}</span>
        {finding.ruleId && <span className="ml-2 break-all text-sm text-muted-foreground">{finding.ruleId}</span>}
      </summary>
      <div className="mt-4 space-y-3 text-sm">
        <p className="break-words text-muted-foreground">{finding.scanner}</p>
        {finding.message && <p className="whitespace-pre-wrap break-words">{finding.message}</p>}
        <a className="inline-flex items-center gap-1 underline" href={sourceHref(repo, scan.commitSha, location)} target="_blank" rel="noreferrer">
          View scanned source <ExternalLink className="size-3" />
        </a>
        <div className="flex flex-wrap items-center gap-3">
          <Button size="sm" onClick={() => review.mutate()} disabled={review.isPending}>
            {review.isPending ? "Reviewing…" : "Review with AI"}
          </Button>
          <span className="text-xs text-muted-foreground">Sends code evidence to the configured AI providers.</span>
        </div>
        {review.error && <p role="alert" className="text-destructive">{review.error.message}</p>}
        {review.data && (
          <div className="space-y-3 border-t pt-3">
            <h3 className="font-semibold">AI review and proposed fix</h3>
            <p className="text-muted-foreground">Any proposed patch is a draft. Build, test, and rescan results are pending independent verification.</p>
            <pre className="whitespace-pre-wrap break-words rounded-md bg-muted p-3 font-mono text-xs">{review.data.explanation}</pre>
            <details>
              <summary className="cursor-pointer font-medium">Flagged code excerpt</summary>
              <pre className="mt-2 overflow-x-auto rounded-md bg-muted p-3 text-xs">{review.data.sourceExcerpt}</pre>
            </details>
            {review.data.relatedContext.length > 0 ? (
              <details>
                <summary className="cursor-pointer font-medium">Retrieved code context</summary>
                <pre className="my-2 max-h-80 overflow-auto rounded-md bg-muted p-3 text-xs">{review.data.relatedExcerpt}</pre>
                <ul className="space-y-1">
                  {review.data.relatedContext.map((citation) => (
                    <li key={sourceHref(repo, scan.commitSha, citation)}>
                      <a className="break-all underline" href={sourceHref(repo, scan.commitSha, citation)} target="_blank" rel="noreferrer">
                        {citation.filePath}{citation.startLine ? `:${citation.startLine}` : ""}
                      </a>
                    </li>
                  ))}
                </ul>
              </details>
            ) : (
              <p className="text-muted-foreground">No matching indexed code at this commit. This review used the flagged file excerpt.</p>
            )}
          </div>
        )}
      </div>
    </details>
  );
}
