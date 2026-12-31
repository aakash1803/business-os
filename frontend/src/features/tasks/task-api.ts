import { queryOptions } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import { apiFetch } from '@/services/api-client';

export type WorkKind = 'LEAD_CALLING' | 'GENERAL';
export type FieldKind = 'TEXT' | 'NUMBER' | 'DATE' | 'LINK';
export type Behaviour = 'SEND_PLAN' | 'TAKE_PAYMENT' | 'LOG';

export interface TaskField {
  label: string;
  kind: FieldKind;
  required: boolean;
  value?: string | null;
}

export interface TaskAction {
  name: string;
  behaviour: Behaviour;
}

export interface TaskTemplate {
  id: string;
  title: string;
  kind: WorkKind;
  fields: TaskField[];
  actions: TaskAction[];
  incentive?: number | null;
}

export interface Task {
  id: string;
  kind: WorkKind;
  title: string;
  details: string | null;
  fields: TaskField[];
  actions: TaskAction[];
  date: string;
  status: 'PENDING' | 'DONE' | 'CANCELLED';
  overdue: boolean;
  total: number;
  done: number;
  incentive?: number | null;
  incentiveState?: 'APPROVED' | 'DECLINED' | null;
  history: { type: string; text: string | null; by: string | null; at: string }[];
}

export interface TaskDay {
  date: string;
  today: string;
  tasks: Task[];
}

export interface NewTask {
  membershipId: string;
  date: string;
  templateId: string | null;
  kind: WorkKind | null;
  title: string | null;
  details: string | null;
  values: string[];
  fromPool: number;
  numbers: string | null;
  incentive: number | null;
}

const base = (tenantId: string) => `/api/tenants/${encodeURIComponent(tenantId)}`;
const one = (tenantId: string, id: string) => `${base(tenantId)}/tasks/${encodeURIComponent(id)}`;
const send = <T = void>(path: string, method: string, body?: unknown) =>
  apiFetch<T>(path, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });

export interface MemberDay {
  membershipId: string;
  tasks: Pick<Task, 'id' | 'kind' | 'title' | 'status' | 'overdue' | 'total' | 'done'>[];
}

export const taskKeys = {
  all: (userSub: string | null | undefined, tenantId: string) =>
    ['tasks', userSub ?? null, tenantId] as const,
};

function query<T>(userSub: string | null | undefined, key: readonly unknown[], path: string) {
  return queryOptions({
    queryKey: key,
    queryFn: () => apiFetch<T>(path),
    enabled: Boolean(userSub),
    retry: shouldRetryQuery,
  });
}

export const templatesQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<TaskTemplate[]>(
    userSub,
    [...taskKeys.all(userSub, tenantId), 'types'],
    `${base(tenantId)}/task-types`,
  );

export const taskEmployeesQueryOptions = (userSub: string | null | undefined, tenantId: string) =>
  query<{ membershipId: string; name: string }[]>(
    userSub,
    [...taskKeys.all(userSub, tenantId), 'employees'],
    `${base(tenantId)}/tasks/employees`,
  );

export const employeeTasksQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  membershipId: string,
  date: string,
) =>
  query<TaskDay>(
    userSub,
    [...taskKeys.all(userSub, tenantId), 'employee', membershipId, date],
    `${base(tenantId)}/tasks?${new URLSearchParams({ membershipId, date })}`,
  );

/** An empty date means today. */
export const myTasksQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) =>
  query<TaskDay>(
    userSub,
    [...taskKeys.all(userSub, tenantId), 'mine', date],
    `${base(tenantId)}/tasks/mine${date ? `?date=${encodeURIComponent(date)}` : ''}`,
  );

export const saveTemplate = (tenantId: string, template: Omit<TaskTemplate, 'id'>, id?: string) =>
  send(
    `${base(tenantId)}/task-types${id ? `/${encodeURIComponent(id)}` : ''}`,
    id ? 'PUT' : 'POST',
    template,
  );
export const reorderTemplates = (tenantId: string, templateIds: string[]) =>
  send(`${base(tenantId)}/task-types/order`, 'PUT', { templateIds });
export const deleteTemplate = (tenantId: string, id: string) =>
  send(`${base(tenantId)}/task-types/${encodeURIComponent(id)}`, 'DELETE');
export const createTask = (tenantId: string, task: NewTask) =>
  send<{ taskId: string; added: number; skipped: number }>(
    `${base(tenantId)}/tasks`,
    'POST',
    task,
  );
export const copyPreviousDay = (tenantId: string, membershipId: string, date: string) =>
  send<{ copied: number }>(`${base(tenantId)}/tasks/copy`, 'POST', { membershipId, date });
export const reorderTasks = (
  tenantId: string,
  membershipId: string,
  date: string,
  taskIds: string[],
) => send(`${base(tenantId)}/tasks/order`, 'PUT', { membershipId, date, taskIds });
export const changeTask = (
  tenantId: string,
  id: string,
  change: {
    title: string;
    details: string | null;
    values: string[];
    incentive: number | null;
  },
) => send(one(tenantId, id), 'PUT', change);
export const deleteTask = (tenantId: string, id: string) => send(one(tenantId, id), 'DELETE');
export const rescheduleTask = (tenantId: string, id: string, date: string) =>
  send(`${one(tenantId, id)}/date`, 'PUT', { date });
export const cancelTask = (tenantId: string, id: string) =>
  send(`${one(tenantId, id)}/cancel`, 'POST');
export const setTaskDone = (tenantId: string, id: string, done: boolean) =>
  send(`${one(tenantId, id)}/done`, 'PUT', { done });
export const addTaskNote = (tenantId: string, id: string, text: string) =>
  send(`${one(tenantId, id)}/notes`, 'POST', { text });
export const logTaskAction = (tenantId: string, id: string, name: string) =>
  send(`${one(tenantId, id)}/actions`, 'POST', { text: name });

/** A WhatsApp message carrying the pay link, to a number or to a contact chosen there. */
export function planMessageUrl(link: string, phone?: string): string {
  const text = encodeURIComponent(`Here is our plan and payment link: ${link}`);
  return `https://wa.me/${phone ? phone.replace('+', '') : ''}?text=${text}`;
}

/** Today on this computer, as yyyy-mm-dd. The server checks against the business's own date. */
export const localToday = () => new Date().toLocaleDateString('en-CA');

/** Everyone's tasks on a day; an empty date means today. */
export const teamTasksQueryOptions = (
  userSub: string | null | undefined,
  tenantId: string,
  date: string,
) =>
  query<MemberDay[]>(
    userSub,
    [...taskKeys.all(userSub, tenantId), 'team', date],
    `/api/tenants/${encodeURIComponent(tenantId)}/tasks/team${date ? `?date=${encodeURIComponent(date)}` : ''}`,
  );
