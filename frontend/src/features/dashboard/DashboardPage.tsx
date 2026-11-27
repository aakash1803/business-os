import { CheckCircle2, Layers, Server } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { env } from '@/lib/env';

export function DashboardPage() {
  return (
    <div className="space-y-8">
      <section className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="space-y-1">
          <div className="flex items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight md:text-3xl">Business OS</h1>
            <Badge variant="secondary">Initialized</Badge>
          </div>
          <p className="text-sm text-muted-foreground md:text-base">
            Multi-tenant SaaS application shell ready for core platform capabilities.
          </p>
        </div>
      </section>

      <section className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Frontend Shell</CardTitle>
            <Layers className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="text-xl font-semibold">React + Vite</div>
            <CardDescription>
              TypeScript, Tailwind CSS, shadcn/ui, React Router, and TanStack Query configured.
            </CardDescription>
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">API Target</CardTitle>
            <Server className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="truncate text-xl font-semibold" title={env.apiBaseUrl}>
              {env.apiBaseUrl}
            </div>
            <CardDescription>
              Configured via <code className="text-xs">VITE_API_BASE_URL</code>.
            </CardDescription>
          </CardContent>
        </Card>

        <Card className="md:col-span-2 lg:col-span-1">
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Workspace Readiness</CardTitle>
            <CheckCircle2 className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent className="space-y-1">
            <div className="text-xl font-semibold">Foundation Ready</div>
            <CardDescription>
              Responsive layout enabled across mobile, tablet, and desktop viewports.
            </CardDescription>
          </CardContent>
        </Card>
      </section>
    </div>
  );
}
