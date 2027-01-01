import { Asterisk, Bot, ChevronDown, Slash, type LucideIcon } from 'lucide-react';
import { useState } from 'react';
import type { StepKind } from '@/features/ai/ai-api';
import { cn } from '@/lib/utils';

export type ProviderId = 'chatgpt' | 'claude' | 'grok';

interface Provider {
  name: string;
  // A stand-in symbol, not the company's logo.
  icon: LucideIcon;
  iconClass: string;
  theme: {
    frame: string;
    menu: string;
    muted: string;
    sent: string;
    reply: string;
    composer: string;
    chip: string;
    send: string;
  };
}

export const PROVIDERS: Record<ProviderId, Provider> = {
  chatgpt: {
    name: 'ChatGPT',
    icon: Bot,
    iconClass: 'text-emerald-600',
    theme: {
      frame: 'bg-white text-neutral-900 border-neutral-200',
      menu: 'bg-white text-neutral-900 border-neutral-200 hover:bg-neutral-100',
      muted: 'text-neutral-500',
      sent: 'rounded-3xl bg-neutral-100',
      reply: '',
      composer: 'rounded-3xl border-neutral-300 bg-white',
      chip: 'rounded-xl border-neutral-200 bg-neutral-50',
      send: 'rounded-full bg-black text-white hover:bg-neutral-800',
    },
  },
  claude: {
    name: 'Claude',
    icon: Asterisk,
    iconClass: 'text-[#d97757]',
    theme: {
      frame: 'bg-[#faf9f5] text-[#3d3929] border-[#e8e4d9]',
      menu: 'bg-[#faf9f5] text-[#3d3929] border-[#e8e4d9] hover:bg-[#f0eee6]',
      muted: 'text-[#83827d]',
      sent: 'rounded-2xl bg-[#f0eee6]',
      reply: 'font-serif',
      composer: 'rounded-2xl border-[#d9d5c8] bg-white',
      chip: 'rounded-lg border-[#e8e4d9] bg-[#faf9f5]',
      send: 'rounded-lg bg-[#d97757] text-white hover:bg-[#c4633f]',
    },
  },
  grok: {
    name: 'Grok',
    icon: Slash,
    iconClass: 'text-current',
    theme: {
      frame: 'bg-black text-neutral-100 border-neutral-800',
      menu: 'bg-neutral-950 text-neutral-100 border-neutral-800 hover:bg-neutral-900',
      muted: 'text-neutral-400',
      sent: 'rounded-2xl bg-neutral-900',
      reply: '',
      composer: 'rounded-2xl border-neutral-700 bg-neutral-950',
      chip: 'rounded-lg border-neutral-800 bg-neutral-900',
      send: 'rounded-full bg-white text-black hover:bg-neutral-200',
    },
  },
};

/** What each step starts with. Text starts with Claude, the only tool tried so far. */
export const DEFAULT_PROVIDER: Record<StepKind, ProviderId> = {
  TEXT: 'claude',
  IMAGE: 'claude',
  VIDEO: 'grok',
};

export function ProviderMenu({
  value,
  disabled,
  onChange,
}: {
  value: ProviderId;
  disabled?: boolean;
  onChange: (provider: ProviderId) => void;
}) {
  const [open, setOpen] = useState(false);
  const { name, icon: Icon, iconClass, theme } = PROVIDERS[value];
  return (
    <div
      className="relative"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false);
      }}
    >
      <button
        type="button"
        aria-label={`Model: ${name}`}
        aria-expanded={open}
        disabled={disabled}
        onClick={() => setOpen(!open)}
        className={cn(
          'flex items-center gap-2 rounded-lg border px-3 py-1.5 text-sm font-medium disabled:opacity-50',
          theme.menu,
        )}
      >
        <Icon className={cn('h-4 w-4', iconClass)} aria-hidden="true" />
        {name}
        <ChevronDown className="h-4 w-4" aria-hidden="true" />
      </button>
      {open && (
        <ul
          className={cn('absolute right-0 z-20 mt-1 w-40 rounded-lg border p-1 shadow-lg', theme.frame)}
        >
          {(Object.keys(PROVIDERS) as ProviderId[]).map((id) => {
            const option = PROVIDERS[id];
            return (
              <li key={id}>
                <button
                  type="button"
                  aria-current={id === value}
                  onClick={() => {
                    setOpen(false);
                    if (id !== value) onChange(id);
                  }}
                  className={cn(
                    'flex w-full items-center gap-2 rounded-md border-0 px-3 py-2 text-sm',
                    theme.menu,
                    id === value && 'font-semibold',
                  )}
                >
                  <option.icon className={cn('h-4 w-4', option.iconClass)} aria-hidden="true" />
                  {option.name}
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
