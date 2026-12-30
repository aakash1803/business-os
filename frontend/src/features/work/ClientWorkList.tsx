import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { myClientWorkQueryOptions } from '@/features/work/work-api';

/** The clients this employee is still making content for. */
export function ClientWorkList({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const clients = useQuery(myClientWorkQueryOptions(userSub, tenantId)).data;
  if (!clients?.length) {
    return null;
  }
  return (
    <section className="space-y-3" aria-label="Client work">
      <h2 className="text-lg font-semibold">Client work</h2>
      <ul className="grid gap-3 xl:grid-cols-2">
        {clients.map((client) => (
          <li key={client.leadId}>
            <Link
              to={`/workspaces/${tenantId}/leads/${client.leadId}/work`}
              className="flex items-center justify-between gap-3 rounded-lg border px-4 py-3 text-sm hover:bg-muted"
            >
              <span>
                <span className="block font-semibold">{client.name}</span>
                <span className="text-muted-foreground">{client.phone}</span>
              </span>
              <span className="shrink-0 text-muted-foreground">
                {client.paid && 'Paid · '}
                {client.done} of {client.total} done
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
