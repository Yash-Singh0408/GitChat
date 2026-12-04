import { RequireAuth } from "@/components/providers/require-auth";
import { VulnerabilitiesDashboard } from "@/components/dashboard/vulnerabilities-dashboard";

export default async function VulnerabilitiesPage({
  params,
}: {
  params: Promise<{ repoId: string }>;
}) {
  const { repoId } = await params;
  return (
    <RequireAuth>
      <VulnerabilitiesDashboard key={repoId} repoId={repoId} />
    </RequireAuth>
  );
}
