import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { myTrainingQueryOptions } from '@/features/training/training-query';

/** Tells an employee why their work is closed, and where to go. */
export function TrainingBanner({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const left = useQuery(myTrainingQueryOptions(userSub, tenantId)).data?.requiredLeft ?? 0;
  if (left === 0) {
    return null;
  }
  return (
    <p
      role="status"
      className="mb-4 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
    >
      Finish {left} required training {left === 1 ? 'item' : 'items'} to start your work.{' '}
      <Link to={`/workspaces/${tenantId}/training`} className="font-semibold underline">
        Open training
      </Link>
    </p>
  );
}
