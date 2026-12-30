import { useQuery, useQueryClient } from '@tanstack/react-query';
import { allowFolder, chooseFolder, savedFolder, type Folder } from '@/features/work/work-folder';

/** The folder on this computer, if one has been chosen and may be used. */
export function useFolder() {
  const client = useQueryClient();
  const query = useQuery({
    queryKey: ['workFolder'],
    queryFn: savedFolder,
    gcTime: 0,
    // A folder handle cannot be compared or copied.
    structuralSharing: false,
  });
  const after = (action: Promise<void>) =>
    // Closing the picker is not an error worth showing.
    void action
      .catch(() => undefined)
      .then(() => client.invalidateQueries({ queryKey: ['workFolder'] }));
  return {
    folder: query.data?.allowed ? query.data.folder : null,
    blocked: query.data && !query.data.allowed ? query.data.folder : null,
    choose: () => after(chooseFolder()),
    allow: (folder: Folder) => after(allowFolder(folder)),
  };
}
