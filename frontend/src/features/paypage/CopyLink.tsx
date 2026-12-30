import { useState } from 'react';
import { Copy, ExternalLink } from 'lucide-react';
import { Button, buttonVariants } from '@/components/ui/button';
import { payLink } from '@/features/paypage/paypage-api';

export function CopyLink({ token }: { token: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <div className="flex flex-wrap gap-2">
      <Button
        type="button"
        onClick={() =>
          void navigator.clipboard.writeText(payLink(token)).then(() => setCopied(true))
        }
      >
        <Copy className="h-4 w-4" aria-hidden="true" />
        {copied ? 'Copied' : 'Copy link'}
      </Button>
      <a
        href={payLink(token)}
        target="_blank"
        rel="noreferrer"
        className={buttonVariants({ variant: 'outline' })}
      >
        <ExternalLink className="h-4 w-4" aria-hidden="true" />
        Preview
      </a>
    </div>
  );
}
