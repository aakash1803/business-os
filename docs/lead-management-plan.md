# Lead management plan

Status: 30 December 2026. Phases 1 to 3 are built; phases 4 and 5 are not.

## 1. Goal

The owner uploads phone numbers. The app shares them among employees each day. Each employee also
receives leads from ads on their own WhatsApp number. Employees work a daily task list; the owner
tracks all of it.

## 2. Who sees what

| | Owner | Everyone else (including admins and managers) |
|---|---|---|
| Leads list and daily tasks | All | Only those currently assigned to them |
| Customers | All | All |
| Lead history, opened from a customer | All | Any customer's, read only unless the lead is theirs |
| Tasks and progress | Every employee | Their own |
| Upload, reassign, settings | Yes | No |

The server enforces this. Only the assigned employee and the owner can change a lead or record a
call. When a lead moves to another employee, the previous one can still read it through the customer
but cannot change it. The owner sees only their own business.

## 3. Core concepts

- **Lead**: a phone number with its source, current employee, status and next follow-up date. One per
  number in each business. It lasts for good.
- **Task**: one piece of work for one day, such as "call this lead". Has a type, so new kinds of work
  can be added without changing leads.
- **Activity**: the history. Calls, outcomes, notes, status changes, reassignments and messages.
  Only ever added to, never edited or deleted.
- **WhatsApp channel**: the business number that belongs to each employee.

### Outcome (one call) and status (the lead overall)

These words are proposed and still need the team's confirmation.

| Outcome | Status afterwards | Follow-up date |
|---|---|---|
| Connected | Employee chooses: Interested, Follow-up, Converted, Not interested, Do not contact | Required for Interested and Follow-up |
| No answer, Busy, Switched off | Unchanged | Tomorrow unless the employee picks another |
| Wrong number | Invalid | None |

Converted, Not interested, Do not contact and Invalid close the lead: no more tasks.

### Leads and customers

**Every lead becomes a customer as soon as it is added**, by upload, by hand or from WhatsApp.

- If a customer with that number exists, the lead links to it (the oldest, if there are several).
- The customer is created with the number only; employees can fill in the name and other details.
- Tapping the customer shows the lead's status and full history.
- Most customers will not have bought anything, so the customer list shows the lead status and can be
  filtered by it, for example Converted only.
- Customers added by hand are not turned into leads.

Every open lead has a next date, so none is forgotten.

## 4. Daily distribution

Each employee has a daily limit, **80** unless the owner sets another number for everyone or for that employee. The list is filled in this order:

1. Their follow-ups due today, or overdue.
2. Their unfinished calls from earlier days (no outcome recorded), oldest first.
3. New leads from the owner's uploads, up to the limit.

Ad leads arriving on their WhatsApp number that day are added **on top** of the 80.

- Follow-ups are promises to a person, so all are shown even if there are more than 80. That day has
  no new or carried-over calls.
- Unfinished calls that do not fit wait for a later day.
- Numbers not handed out stay in the pool.

### When it runs

**Now: the owner presses Generate.** It builds or tops up today's list for everyone who has checked
in, and from noon also moves absent employees' follow-ups. The automatic runs below are built but
switched off (`app.leads.auto-distribution`, or the `LEADS_AUTO_DISTRIBUTION` variable).

**At check-in.** The employee's list is built the first time they check in that day. Checking out and
in again changes nothing. Their share of new leads is the smaller of:

- the room left under 80, and
- the pool divided by the number of active employees who have not had a list today, rounded up.

So a small pool is shared evenly rather than taken by whoever arrives first.

**At 12 noon** (business timezone), once a day:

1. Follow-ups due today that belong to anyone who has not checked in move, with their history, to
   those who have, spread evenly.
2. To stay at 80, each receiver returns the same number of untouched new leads to the pool.
3. Leads left in the pool are shared among present employees who have room.

Unfinished calls of an absent employee stay with them. The owner can reassign them.

Someone who checks in after noon gets a list from what remains; moved follow-ups do not come back.
If nobody has checked in, nothing moves and the follow-ups show as overdue to the owner.

Both runs must be safe to repeat and safe when two people check in at once: lock the pool rows being
assigned, and keep a unique record of each employee's list per day.

## 5. Data model

New tables, all with `tenant_id` and the usual audit columns. The first migration would be `V15`.

| Table | Main columns | Rules |
|---|---|---|
| `lead` | phone, source (`OWNER_UPLOAD`, `AD_WHATSAPP`), assigned_membership_id (empty = pool), status, next_follow_up_date, customer_id (required), version | unique (tenant_id, phone) |
| `lead_activity` | lead_id, type, outcome, note, old and new status, membership_id, occurred_at | insert only |
| `lead_task` | lead_id, type (`CALL`), membership_id, due_date, state (`PENDING`, `DONE`, `MOVED`), completed_at | unique (lead_id, type, due_date) |
| `daily_list` | membership_id, work_date, built_at | unique (membership_id, work_date) |
| `lead_import` | uploaded_by, total, added, duplicate, invalid | |
| `whatsapp_channel` | membership_id, number | unique number |
| `whatsapp_message` | provider_message_id, channel_id, lead_id, direction, body, received_at | unique provider_message_id |

Phone numbers are stored in one format (`+91…`) so that duplicates are recognised.

Index `lead` on (tenant, assigned employee, next date) and (tenant, status), and `lead_task` on
(tenant, employee, due date, state). Page every list. At 10 employees and 100 leads a day this is
about 365,000 leads a year, which PostgreSQL handles comfortably.

`version` stops two people saving over each other, for example when the owner reassigns a lead while
an employee is updating it.

## 6. Code structure

One application, new packages beside the existing ones:

- `lead`: leads, activity, uploads, assignment.
- `task`: daily lists, distribution, outcomes.
- `messaging`: WhatsApp channels and messages, behind an interface so the provider can change.

Each owns its tables and is used through its service. Access checks go through the existing
`TenantService`; check-in comes from the existing attendance module.

## 7. Screens

**Employee**
- *Today*: one card per task type, with progress ("Calls: 37 of 100").
- *Call list*: follow-ups first, then carried over, then new; filter by state.
- *Lead*: number (tap to call), status, history, record outcome, follow-up date, note, WhatsApp link.

**Customers** (existing screens, extended)
- *List*: adds lead status and a filter for it (with phase 2, when statuses start changing).
- *Customer*: adds the lead's status, assigned employee and history.

**Owner**
- *Leads*: paste or upload numbers, see the pool, search, reassign.
- *Team progress*: per employee: assigned, done, pending, overdue, converted, attendance; by date.
- *Employee*: their list and statuses. *Lead*: everything, including full history.

## 8. Build order

Each phase sits behind a feature flag in `frontend/src/lib/features.ts` and ships with tests.

| Phase | Delivers | Done when |
|---|---|---|
| 0 | Commit the current work | Clean working tree |
| 1 | Leads, upload, duplicate handling, a customer for each lead, manual assign, access rules | Owner uploads; numbers appear under Customers; an employee's lead list shows only their own |
| 2 | Check-in distribution, call list, outcomes, follow-ups, noon run, manual ad leads | A full day can be worked |
| 3 | Owner progress screens | Owner can trace any lead and employee |
| 4 | WhatsApp automation | A message to a number creates or updates that employee's lead |
| 5 | Further task types | |

Tests that matter most: distribution (even share, limit of 80, repeat runs, two check-ins at once,
noon moves) and access (an employee cannot reach another's lead).

## 9. WhatsApp (phase 4)

Automating this needs Meta's WhatsApp Business Platform. Before designing it, check the current rules
and costs for registering one number per employee, business verification, and whether those numbers
can still be used in the WhatsApp phone app.

The incoming webhook must verify the sender's signature, ignore repeat deliveries and reply quickly.
Until then, employees add ad leads by hand.

## 10. Keeping it safe to change

- Add new migrations; never edit applied ones.
- Keep the history insert-only, so later reports can use old data.
- Keep outcomes, statuses, the limit of 80 and the noon cut-off in one place each.
- Personal data: record "Do not contact" and honour it, including on re-upload.

## 11. Decided for phase 2

- No answer, busy and switched off come back the next day; after 5 in a row the lead goes to the owner for review.
- A suspended employee's open leads return to the pool.
- Daily lists live in the `lead` package; a separate `task` package can be split out with a second task type.

## 12. Still to confirm

1. A lead already with employee A messages employee B's WhatsApp number. Proposed: move it to B, who
   can reply, and record the move. Until then, adding it by hand is refused.
