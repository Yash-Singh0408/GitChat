export type IndexStatus = "PENDING" | "INDEXING" | "READY" | "FAILED";

export type User = {
    id: string;
    githubId: number;
    githubUsername: string;
    displayName: string;
    avatarUrl: string | null; 
}

export type Repository = {
  id: string;
  githubRepoId: number;
  owner: string;
  name: string;
  fullName: string;
  isPrivate: boolean;
  defaultBranch: string;
  language: string | null;
  htmlUrl: string | null;
  description: string | null;
  indexStatus: IndexStatus;
  indexedAt: string | null;
  indexedCommitSha: string | null;
  chunkCount: number;
  filesTotal: number;
  filesProcessed: number;
  errorMessage: string | null;

  createdAt: string | null;
updatedAt: string | null;
};

export type IndexStatusResponse = {
  repositoryId: string;
  indexStatus: IndexStatus;
  filesTotal: number;
  filesProcessed: number;
  chunkCount: number;
  indexedAt: string | null;
  errorMessage: string | null;
};

export type ChatSession = {
  id: string;
  repositoryId: string;
  title: string;
  createdAt: string;
};

export type Citation = {
  filePath: string;
  startLine: number | null;
  endLine: number | null;
  language: string | null;
};

export type SecurityScan = {
  id: string;
  commitSha: string;
  findingCount: number;
  skippedCount: number;
  createdAt: string;
  status: "RUNNING" | "COMPLETED" | "FAILED";
  errorMessage: string | null;
};

export type SecurityFinding = {
  id: number;
  scanner: string;
  ruleId: string;
  level: "error" | "warning" | "note" | "none";
  message: string;
  path: string;
  line: number;
  endLine: number;
};

export type SecurityScanDetail = {
  summary: SecurityScan;
  findings: SecurityFinding[];
};

export type SecurityReview = {
  explanation: string;
  sourceExcerpt: string;
  evidence: Citation;
  relatedContext: Citation[];
  relatedExcerpt: string;
};

export type ChatMessage = {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  citations: Citation[];
  createdAt: string;
};

export type TreeNode = {
  name: string;
  type: "FILE" | "DIRECTORY";
  children?: TreeNode[];
};

export class ApiError extends Error {
    status: number;

   constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}


export function getApiBaseUrl() {
  return process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8080";
}

export function getGithubLoginUrl() {
  return `${getApiBaseUrl()}/oauth2/authorization/github`;
}

async function parseError(response: Response): Promise<string> {
    try{
        const data = await response.json();
        return data.message ?? data.error ?? response.statusText;
    } catch {
        return response.statusText || "Request failed";
    }
}

export async function apiFetch<T>(
  path: string,
  init?: RequestInit,
): Promise<T> {
  const res = await fetch(`${getApiBaseUrl()}${path}`, {
    ...init,
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
      ...(init?.headers ?? {}),
    },
  });

  if (!res.ok) {
    throw new ApiError(res.status, await parseError(res));
  }

  if (res.status === 204) {
    return undefined as T;
  }

  return res.json() as Promise<T>;
}

export const api = {
  me: () => apiFetch<User>("/api/auth/me"),
  logout: () =>
    apiFetch<void>("/api/auth/logout", {
      method: "POST",
    }),

    // Repositories
    listRepos:(refresh=true)=>
    apiFetch<Repository[]>(`/api/repos?refresh=${refresh}`),

    // Repository
    getRepo:(id:string)=>apiFetch<Repository>(`/api/repos/${id}`),

    // Indexing
    startIndex:(id:string)=>
      apiFetch<Repository>(`/api/repos/${id}/index`,{
      method:"POST"
    }),
    indexStatus:(id:string)=>apiFetch<IndexStatusResponse>(`/api/repos/${id}/status`),

    // Repository Tree
    getRepositoryTree: (id: string) =>
      apiFetch<TreeNode>(`/api/repos/${id}/tree`),

    // create Chat
    createSession: (repositoryId: string, title?: string) =>
    apiFetch<ChatSession>("/api/chat/sessions", {
      method: "POST",
      body: JSON.stringify({ repositoryId, title }),
    }),

    //listSessions
  listSessions: (repositoryId: string) =>
    apiFetch<ChatSession[]>(
      `/api/chat/sessions?repositoryId=${encodeURIComponent(repositoryId)}`
    ),

    // getMessages
  getMessages: (sessionId: string) =>
    apiFetch<ChatMessage[]>(`/api/chat/sessions/${sessionId}`),

  listSecurityScans: (repoId: string) =>
    apiFetch<SecurityScan[]>(`/api/repos/${repoId}/security/scans`),
  runSecurityScan: (repoId: string, commitSha: string) =>
    apiFetch<SecurityScan>(`/api/repos/${repoId}/security/scans/run`, {
      method: "POST",
      body: JSON.stringify({ commitSha }),
    }),
  importSecurityScan: (repoId: string, commitSha: string, sarif: string) =>
    apiFetch<SecurityScanDetail>(`/api/repos/${repoId}/security/scans`, {
      method: "POST",
      body: JSON.stringify({ commitSha, sarif }),
    }),
  getSecurityScan: (repoId: string, scanId: string) =>
    apiFetch<SecurityScanDetail>(`/api/repos/${repoId}/security/scans/${scanId}`),
  reviewSecurityFinding: (repoId: string, scanId: string, findingId: number) =>
    apiFetch<SecurityReview>(`/api/repos/${repoId}/security/scans/${scanId}/findings/${findingId}/review`, {
      method: "POST",
    }),
};
