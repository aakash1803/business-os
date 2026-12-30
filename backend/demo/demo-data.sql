-- DELETES EVERY BUSINESS IN THE DATABASE and creates one demo business.
-- For a developer's machine only. Run it with generate-demo-data.ps1, which backs up first.
-- Real sign-ins (app_user) are kept, and one of them becomes the owner of the demo business.
-- Everything here runs in one transaction: if any part fails, nothing changes.
-- LOCAL ONLY: it refuses to run unless the session says demo.environment = 'local' (the
-- PowerShell script sets this) and the database is the local one (or the tests' 'test').

DROP TABLE IF EXISTS ctx, staff, person, st, svc, pln, sale, pool, camp;

-- Who will own the demo business: the named email, else whoever already owns one.
CREATE TEMP TABLE ctx AS
SELECT gen_random_uuid() AS tenant,
       u.id AS owner,
       u.name AS owner_name,
       (now() AT TIME ZONE 'Asia/Kolkata')::date AS today
FROM app_user u
WHERE u.cognito_sub NOT LIKE 'demo-%'
  AND current_setting('demo.environment', true) = 'local'
  AND current_database() IN ('business_os', 'test')
  AND (COALESCE(current_setting('demo.owner_email', true), '') = ''
       OR lower(u.email) = lower(current_setting('demo.owner_email', true)))
ORDER BY EXISTS (SELECT 1 FROM tenant_membership m WHERE m.user_id = u.id AND m.role = 'OWNER') DESC,
         u.created_at
LIMIT 1;

DO $$
BEGIN
    IF current_setting('demo.environment', true) IS DISTINCT FROM 'local'
       OR current_database() NOT IN ('business_os', 'test') THEN
        RAISE EXCEPTION 'Refused: demo data is for a local database only. Use generate-demo-data.ps1.';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM ctx) THEN
        RAISE EXCEPTION 'No signed-in user found. Sign in to the app once (check the email), then run this again.';
    END IF;
    EXECUTE (SELECT 'TRUNCATE ' || string_agg(quote_ident(tablename), ', ') || ' CASCADE'
             FROM pg_tables
             WHERE schemaname = 'public'
               AND tablename NOT IN ('app_user', 'referral_code', 'flyway_schema_history'));
END $$;

DELETE FROM app_user WHERE cognito_sub LIKE 'demo-%';

-- The business -------------------------------------------------------------------------------

INSERT INTO tenant (id, name, business_type, status, created_at, created_by, updated_at, updated_by)
SELECT tenant, 'BrightReach Media (Demo)', 'OTHER', 'ACTIVE', now() - interval '90 days', owner, now(), owner FROM ctx;

INSERT INTO tenant_membership (id, tenant_id, user_id, role, status, onboarding_pending, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, owner, 'OWNER', 'ACTIVE', false, now() - interval '90 days', owner, now(), owner FROM ctx;

INSERT INTO tenant_subscription (id, user_id, tenant_id, source, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), owner, tenant, 'PAID', now(), owner, now(), owner FROM ctx;

INSERT INTO tenant_configuration (id, tenant_id, preferred_language, timezone, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, 'en', 'Asia/Kolkata', now(), owner, now(), owner FROM ctx;

INSERT INTO tenant_profile (id, tenant_id, owner_name, description, phone, address_line1, city, state, postal_code, country_code, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, owner_name, 'Advertising, social media and news coverage', '9000099999',
       '12 MG Road', 'Ahmedabad', 'Gujarat', '380009', 'IN', now(), owner, now(), owner FROM ctx;

INSERT INTO operating_day_schedule (id, tenant_id, day_of_week, is_working_day, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, d, d <> 'SUNDAY', now(), owner, now(), owner
FROM ctx, unnest(ARRAY['MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY']) d;

INSERT INTO operating_shift (id, tenant_id, day_schedule_id, shift_index, open_time, close_time, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant_id, id, 0, '09:30', '18:30', now(), created_by, now(), updated_by
FROM operating_day_schedule WHERE is_working_day;

-- 12 staff: 2 managers, 8 telecallers, a designer and a marketing executive --------------------

CREATE TEMP TABLE staff AS
SELECT v.n, v.first_name, v.last_name, v.job, v.task_count, v.job = 'Telecaller' AS caller,
       gen_random_uuid() AS uid, gen_random_uuid() AS mid
FROM (VALUES
    (1,  'Neha',   'Desai',   'Manager', 7),
    (2,  'Vikram', 'Rao',     'Manager', 6),
    (3,  'Ravi',   'Shah',    'Telecaller', 8),
    (4,  'Meena',  'Iyer',    'Telecaller', 6),
    (5,  'Asha',   'Patel',   'Telecaller', 12),
    (6,  'Imran',  'Sheikh',  'Telecaller', 9),
    (7,  'Kiran',  'Joshi',   'Telecaller', 7),
    (8,  'Pooja',  'Nair',    'Telecaller', 10),
    (9,  'Sandeep','Verma',   'Telecaller', 6),
    (10, 'Farah',  'Khan',    'Telecaller', 11),
    (11, 'Arjun',  'Mehta',   'Designer', 9),
    (12, 'Divya',  'Pillai',  'Marketing executive', 8)
) AS v(n, first_name, last_name, job, task_count);

INSERT INTO app_user (id, cognito_sub, email, name, status, created_at, created_by, updated_at, updated_by)
SELECT uid, 'demo-' || n, lower(first_name || '.' || last_name) || '@demo.example.com',
       first_name || ' ' || last_name, 'ACTIVE', now() - interval '90 days', uid, now(), uid FROM staff WHERE EXISTS (SELECT 1 FROM ctx);

INSERT INTO tenant_membership (id, tenant_id, user_id, role, status, onboarding_pending, first_name, last_name, phone, block, address, city, state, pincode, created_at, created_by, updated_at, updated_by)
SELECT s.mid, c.tenant, s.uid, 'STAFF', 'ACTIVE', false, s.first_name, s.last_name, '90001' || lpad(s.n::text, 5, '0'),
       'A-' || s.n, 'Navrangpura', 'Ahmedabad', 'Gujarat', '380009', now() - interval '90 days', c.owner, now(), c.owner
FROM staff s, ctx c;

INSERT INTO tenant_role (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, r, now(), owner, now(), owner
FROM ctx, unnest(ARRAY['Manager','Telecaller','Designer','Marketing executive']) r;

INSERT INTO tenant_role_permission (role_id, permission)
SELECT r.id, p FROM tenant_role r,
     unnest(ARRAY['LEADS_VIEW_ALL','LEADS_MANAGE','RECORDS_MANAGE','REVENUE_VIEW','TRAINING_MANAGE','TASKS_ASSIGN']) p
WHERE r.name = 'Manager';

INSERT INTO membership_role (membership_id, role_id)
SELECT s.mid, r.id FROM staff s JOIN tenant_role r ON r.name = s.job;

-- Training, already completed (unfinished required training would lock the calling screens).
INSERT INTO training_item (id, tenant_id, role_id, position, title, url, required, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), r.tenant_id, r.id, v.pos, v.title, 'https://example.com/training/' || v.pos, true, now(), r.created_by, now(), r.created_by
FROM tenant_role r
JOIN (VALUES
    ('Telecaller', 0, 'How to open a call'), ('Telecaller', 1, 'Handling a no'),
    ('Designer', 0, 'Our brand basics'), ('Marketing executive', 0, 'Running an ad campaign')
) AS v(job, pos, title) ON v.job = r.name;

INSERT INTO training_progress (id, tenant_id, membership_id, item_id, completed_at, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), i.tenant_id, s.mid, i.id, now() - interval '60 days', now(), s.uid, now(), s.uid
FROM training_item i JOIN tenant_role r ON r.id = i.role_id JOIN staff s ON s.job = r.name;

-- Attendance for two months, Sundays off. One person has not checked in today.
INSERT INTO attendance (id, tenant_id, membership_id, work_date, check_in_at, check_out_at, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, c.today - d,
       LEAST(((c.today - d) + time '09:25' + make_interval(mins => (s.n * 7 + d) % 25)) AT TIME ZONE 'Asia/Kolkata', now() - interval '5 minutes'),
       CASE WHEN d = 0 THEN NULL ELSE ((c.today - d) + time '18:35') AT TIME ZONE 'Asia/Kolkata' END,
       now(), s.uid, now(), s.uid
FROM ctx c, staff s, generate_series(0, 59) d
WHERE (d = 0 AND s.n <> 12) OR (d > 0 AND extract(isodow FROM c.today - d) <> 7);

-- Lead statuses, the same as a new business gets ----------------------------------------------

CREATE TEMP TABLE st AS
SELECT gen_random_uuid() AS id, v.*
FROM (VALUES
    ('New', 'OPEN', 'NEW', false, 0), ('Interested', 'OPEN', NULL, false, 1),
    ('Follow-up', 'OPEN', NULL, false, 2), ('Ready for payment', 'OPEN', NULL, true, 3),
    ('Converted', 'WON', 'CONVERTED', false, 4), ('Not interested', 'LOST', NULL, false, 5),
    ('Do not contact', 'DO_NOT_CONTACT', 'DO_NOT_CONTACT', false, 6), ('Invalid', 'INVALID', 'INVALID', false, 7)
) AS v(name, category, built_in, takes_payment, position);

INSERT INTO lead_status (id, tenant_id, name, category, built_in, takes_payment, position, retired, created_at, created_by, updated_at, updated_by)
SELECT s.id, c.tenant, s.name, s.category, s.built_in, s.takes_payment, s.position, false, now(), c.owner, now(), c.owner
FROM st s, ctx c;

-- 640 leads. 1-125 bought something, 561-640 are unassigned. The numbers are made up: do not dial them.
CREATE TEMP TABLE person AS
SELECT i,
       gen_random_uuid() AS lead_id,
       gen_random_uuid() AS customer_id,
       (ARRAY['Amit','Priya','Rahul','Sneha','Jignesh','Kavita','Manish','Ritu','Suresh','Nisha','Deepak','Anita','Harsh','Komal','Yusuf','Bhavna'])[1 + i % 16] AS first_name,
       (ARRAY['Patel','Shah','Mehta','Sharma','Trivedi','Gupta','Pandya','Rathod','Solanki','Ansari','Dave','Kapoor','Chauhan'])[1 + i % 13] AS last_name,
       CASE WHEN i <= 560 THEN 3 + i % 8 END AS caller_n,
       CASE WHEN i % 5 < 3 THEN i % 30 ELSE 30 + i % 30 END AS age,
       CASE
           WHEN i IN (12, 13) THEN 'Follow-up'
           WHEN i <= 125 THEN 'Converted'
           WHEN i > 560 THEN 'New'
           WHEN (i * 37) % 100 < 30 THEN 'New'
           WHEN (i * 37) % 100 < 52 THEN 'Interested'
           WHEN (i * 37) % 100 < 70 THEN 'Follow-up'
           WHEN (i * 37) % 100 < 76 THEN 'Ready for payment'
           WHEN (i * 37) % 100 < 92 THEN 'Not interested'
           WHEN (i * 37) % 100 < 95 THEN 'Do not contact'
           ELSE 'Invalid'
       END AS status
FROM generate_series(1, 640) i;

INSERT INTO customer (id, tenant_id, customer_type, display_name, first_name, last_name, email, phone, status, created_at, created_by, updated_at, updated_by)
SELECT p.customer_id, c.tenant, 'PERSON', p.first_name || ' ' || p.last_name, p.first_name, p.last_name,
       lower(p.first_name) || p.i || '@example.com', '+9190000' || lpad(p.i::text, 5, '0'), 'ACTIVE',
       now() - make_interval(days => p.age), c.owner, now(), c.owner
FROM person p, ctx c;

INSERT INTO lead (id, tenant_id, phone, source, assigned_membership_id, customer_id, next_follow_up_date, status_id, unanswered_attempts, needs_review, version, created_at, created_by, updated_at, updated_by)
SELECT p.lead_id, c.tenant, '+9190000' || lpad(p.i::text, 5, '0'),
       CASE WHEN p.i % 6 = 0 THEN 'AD_WHATSAPP' ELSE 'OWNER_UPLOAD' END,
       s.mid, p.customer_id,
       CASE WHEN st.category <> 'OPEN' OR p.status = 'New' THEN NULL
            WHEN p.i % 17 = 0 THEN c.today - 2
            ELSE c.today + 1 + p.i % 6 END,
       st.id, 0, p.i % 151 = 0, 0,
       now() - make_interval(days => p.age, mins => p.i % 300), c.owner, now(), c.owner
FROM person p
CROSS JOIN ctx c
JOIN st ON st.name = p.status
LEFT JOIN staff s ON s.n = p.caller_n;

INSERT INTO lead_settings (id, tenant_id, default_daily_limit, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, 40, now(), owner, now(), owner FROM ctx;

INSERT INTO lead_daily_limit (id, tenant_id, membership_id, daily_limit, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, 40, now(), c.owner, now(), c.owner FROM staff s, ctx c WHERE s.caller;

-- Twelve weeks of calls, so that the activity charts and past days have something to show.
INSERT INTO lead_activity (id, tenant_id, lead_id, type, outcome, status_id, note, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, p.lead_id, 'CALL',
       (ARRAY['CONNECTED','CONNECTED','CONNECTED','NO_ANSWER','BUSY','SWITCHED_OFF'])[1 + (d + k + s.n) % 6],
       st.id,
       CASE WHEN (d + k) % 9 = 0 THEN 'Asked to call back after checking the budget' END,
       ((c.today - d) + time '10:00' + make_interval(mins => k * 11)) AT TIME ZONE 'Asia/Kolkata',
       s.uid, now(), s.uid
FROM ctx c
CROSS JOIN staff s
CROSS JOIN generate_series(1, 83) d
CROSS JOIN LATERAL generate_series(1, 16 + (d * 7 + s.n * 5) % 24 + (83 - d) / 12) k
JOIN person p ON p.i = s.n - 2 + 8 * ((d * 13 + k) % 70)
JOIN st ON st.name = p.status
WHERE s.caller AND extract(isodow FROM c.today - d) <> 7;

INSERT INTO lead_task (id, tenant_id, lead_id, membership_id, type, kind, state, due_date, created_at, created_by, updated_at, updated_by)
SELECT DISTINCT ON (a.lead_id, (a.created_at AT TIME ZONE 'Asia/Kolkata')::date)
       gen_random_uuid(), a.tenant_id, a.lead_id, s.mid, 'CALL', 'FOLLOW_UP', 'DONE',
       (a.created_at AT TIME ZONE 'Asia/Kolkata')::date, a.created_at, c.owner, a.created_at, c.owner
FROM lead_activity a JOIN staff s ON s.uid = a.created_by, ctx c
WHERE (a.created_at AT TIME ZONE 'Asia/Kolkata')::date >= c.today - 14;

-- Services, plans and money settings -----------------------------------------------------------

CREATE TEMP TABLE svc AS
SELECT gen_random_uuid() AS id, v.*
FROM (VALUES
    (1, 'Advert text', 'TEXT', true, 'Ask for the business details and card. Get the client''s approval.',
        'Write advertisement points in {language} for this business:' || E'\n' || '{business_details}'),
    (2, 'Advert image', 'IMAGE', true, 'Use the approved text and the client''s logo.',
        'Design a square advertisement image with this text:' || E'\n' || '{approved_text}'),
    (3, 'Advert video', 'VIDEO', false, 'Ten seconds, from the approved image.',
        'Make a short advertisement video from the attached image and this text:' || E'\n' || '{approved_text}'),
    (4, 'Website link', 'WEBSITE', false, 'Add the client''s website address.', NULL),
    (5, 'Social media campaign', 'AD_CAMPAIGN', false, 'Run the advert with the plan''s budget and note the results.', NULL),
    (6, 'News story', 'GENERAL', false, '300 words, then publish on the portal.', NULL)
) AS v(n, name, type, before_payment, instructions, prompt);

INSERT INTO service (id, tenant_id, name, type, before_payment, instructions, prompt, created_at, created_by, updated_at, updated_by)
SELECT s.id, c.tenant, s.name, s.type, s.before_payment, s.instructions, s.prompt, now(), c.owner, now(), c.owner
FROM svc s, ctx c;

CREATE TEMP TABLE pln AS
SELECT v.n, gen_random_uuid() AS id, v.name, v.price::numeric(12, 2) AS price, v.services,
       jsonb_build_array(
           jsonb_build_object('name', 'Ad budget', 'kind', 'AMOUNT', 'value', round(v.price * 0.30), 'visible', true, 'incentive', false, 'adBudget', true),
           jsonb_build_object('name', 'Incentive', 'kind', 'PERCENT', 'value', 10, 'visible', true, 'incentive', true, 'adBudget', false),
           jsonb_build_object('name', 'Office costs', 'kind', 'PERCENT', 'value', 20, 'visible', false, 'incentive', false, 'adBudget', false)) AS cost_lines,
       -- What a payment keeps: the sample services, then the plan's own, in order.
       (SELECT jsonb_agg(jsonb_build_object('title', s.name, 'details', s.instructions, 'type', s.type,
                                            'prompt', s.prompt, 'beforePayment', s.before_payment) ORDER BY s.n)
        FROM svc s WHERE s.before_payment OR s.n = ANY (v.services)) AS steps
FROM (VALUES
    (1, 'Starter', 1999, ARRAY[5]),
    (2, 'Intermediate', 4999, ARRAY[3, 5]),
    (3, 'Business', 7999, ARRAY[3, 4, 5]),
    (4, 'Premium', 11999, ARRAY[3, 4, 5, 6])
) AS v(n, name, price, services);

INSERT INTO billing_plan (id, tenant_id, name, amount, features, button_label, cost_lines, created_at, created_by, updated_at, updated_by)
SELECT p.id, c.tenant, p.name, p.price, E'Advert text and image\nSupport on WhatsApp', 'Pay now', p.cost_lines,
       now() + make_interval(secs => p.n), c.owner, now(), c.owner
FROM pln p, ctx c;

INSERT INTO plan_service (plan_id, service_id, position)
SELECT p.id, s.id, x.position - 1
FROM pln p
CROSS JOIN LATERAL unnest(p.services) WITH ORDINALITY AS x(n, position)
JOIN svc s ON s.n = x.n;
INSERT INTO money_settings (id, tenant_id, gst_percent, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, 18, now(), owner, now(), owner FROM ctx;

INSERT INTO payment_account (id, tenant_id, label, payee_name, upi_id, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), tenant, 'Main account', 'BrightReach Media', 'demo@okexample', now(), owner, now(), owner FROM ctx;

INSERT INTO pay_link (id, tenant_id, membership_id, account_id, token, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, a.id, replace(gen_random_uuid()::text, '-', ''), now(), c.owner, now(), c.owner
FROM staff s, ctx c, payment_account a WHERE s.caller;

-- 125 sales over two months, more of them lately: 3 waiting, 2 rejected, the rest confirmed.
CREATE TEMP TABLE sale AS
SELECT p.i, gen_random_uuid() AS id, p.lead_id, s.mid AS seller_mid, s.uid AS seller_uid, pl.id AS plan_id, pl.price,
       c.today - d.back AS paid_on,
       LEAST(((c.today - d.back) + time '11:00' + make_interval(mins => (p.i * 41) % 420)) AT TIME ZONE 'Asia/Kolkata',
             now() - make_interval(mins => p.i)) AS at,
       CASE WHEN p.i <= 3 THEN 'REPORTED' WHEN p.i IN (12, 13) THEN 'REJECTED' ELSE 'CONFIRMED' END AS status,
       jsonb_build_object('planId', pl.id, 'planName', pl.name, 'price', pl.price,
                          'gstPercent', 18, 'costLines', pl.cost_lines, 'steps', pl.steps) AS terms
FROM person p
JOIN staff s ON s.n = p.caller_n
JOIN pln pl ON pl.n = 1 + (p.i * 7) % 4
CROSS JOIN ctx c
CROSS JOIN LATERAL (SELECT CASE WHEN p.i <= 3 THEN 0 ELSE floor(60 * power((p.i - 1) / 125.0, 1.4))::int END AS back) d
WHERE p.i <= 125;

INSERT INTO lead_payment (id, tenant_id, lead_id, amount, paid_on, status, terms, seller_membership_id, previous_status_id, decided_at, reject_reason, reference, decided_by, created_at, created_by, updated_at, updated_by)
SELECT x.id, c.tenant, x.lead_id, x.price, x.paid_on, x.status, x.terms, x.seller_mid,
       (SELECT id FROM st WHERE name = 'Ready for payment'),
       CASE WHEN x.status <> 'REPORTED' THEN x.at END,
       CASE WHEN x.status = 'REJECTED' THEN 'Money not received' END,
       'DEMO-UPI-' || lpad(x.i::text, 6, '0'),
       CASE WHEN x.status <> 'REPORTED' THEN c.owner END,
       x.at, x.seller_uid, x.at, x.seller_uid
FROM sale x, ctx c;

INSERT INTO lead_activity (id, tenant_id, lead_id, type, amount, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, x.lead_id, 'PAYMENT', x.price, x.at, x.seller_uid, x.at, x.seller_uid
FROM sale x, ctx c;

INSERT INTO incentive (id, tenant_id, membership_id, payment_id, amount, earned_on, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, x.seller_mid, x.id, round(x.price * 0.10, 2), x.paid_on, x.at, c.owner, x.at, c.owner
FROM sale x, ctx c WHERE x.status = 'CONFIRMED';

-- Incentives older than two weeks have been paid out.
INSERT INTO payout (id, tenant_id, membership_id, amount, paid_on, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, i.membership_id, sum(i.amount), c.today - 14, now() - interval '14 days', c.owner, now(), c.owner
FROM incentive i, ctx c WHERE i.earned_on < c.today - 14
GROUP BY c.tenant, c.owner, c.today, i.membership_id;

UPDATE incentive i SET payout_id = p.id FROM payout p, ctx c
WHERE p.membership_id = i.membership_id AND i.earned_on < c.today - 14;

-- Today's tasks: 6 to 12 for each of the 12 staff ----------------------------------------------

CREATE TEMP TABLE pool AS
SELECT v.job, row_number() OVER (PARTITION BY v.job) - 1 AS idx, v.title, v.details, v.incentive::numeric(12, 2) AS incentive,
       count(*) OVER (PARTITION BY v.job) AS size
FROM (VALUES
    ('Telecaller', 'Follow up on interested leads', 'Call everyone who asked for a callback', NULL),
    ('Telecaller', 'Send plan details on WhatsApp', 'To leads who showed interest today', NULL),
    ('Telecaller', 'Collect pending payments', 'Leads marked ready for payment', 100),
    ('Telecaller', 'Update lead notes', 'Every call needs a short note', NULL),
    ('Telecaller', 'Share testimonials with warm leads', NULL, NULL),
    ('Telecaller', 'Reply to ad enquiries', 'Answer within 30 minutes', 50),
    ('Telecaller', 'Confirm client requirements', 'For yesterday''s sales', NULL),
    ('Telecaller', 'Check duplicate or wrong numbers', NULL, NULL),
    ('Telecaller', 'Ask two clients for referrals', NULL, 100),
    ('Telecaller', 'Role play: price objection', 'With your manager, 15 minutes', NULL),
    ('Telecaller', 'Send end of day summary', NULL, NULL),
    ('Telecaller', 'Schedule tomorrow''s callbacks', NULL, NULL),
    ('Manager', 'Morning team huddle', 'Targets for the day', NULL),
    ('Manager', 'Review yesterday''s calls', 'Listen for missed follow-ups', NULL),
    ('Manager', 'Distribute new leads', NULL, NULL),
    ('Manager', 'Check pending client deliveries', NULL, NULL),
    ('Manager', 'Coach one telecaller', '20 minutes, one to one', NULL),
    ('Manager', 'Verify payments received', 'Match against the bank statement', NULL),
    ('Manager', 'Prepare daily report for owner', NULL, NULL),
    ('Manager', 'Plan tomorrow''s work', NULL, NULL),
    ('Designer', 'Design festival greeting post', 'New Year theme', 100),
    ('Designer', 'Resize ads for stories', NULL, NULL),
    ('Designer', 'Edit client reel', '30 seconds, with captions', 150),
    ('Designer', 'Update the price list creative', NULL, NULL),
    ('Designer', 'Thumbnail for news video', NULL, NULL),
    ('Designer', 'Organise the asset folder', NULL, NULL),
    ('Marketing executive', 'Check ad account performance', 'Note cost per lead', NULL),
    ('Marketing executive', 'Post on the business page', NULL, NULL),
    ('Marketing executive', 'Reply to comments and messages', NULL, 50),
    ('Marketing executive', 'Research competitor offers', NULL, NULL)
) AS v(job, title, details, incentive);

-- Delivery work for the eight newest confirmed sales, one at each stage:
-- jobs 1-4 have their campaign given out, 5-6 wait in the owner's queue, 7-8 are still with the
-- seller, who has not made the video yet. A NULL status is given out but not started.
CREATE TEMP TABLE camp AS
SELECT v.* FROM (VALUES
    (1, 11, 'RUNNING'), (2, 12, 'COMPLETED'), (3, 11, 'PAUSED'), (4, 12, NULL)
) AS v(job_no, staff_n, status);

INSERT INTO job (id, tenant_id, lead_id, payment_id, title, actual_costs, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, x.lead_id, x.id, x.terms ->> 'planName', '{}', x.at, c.owner, x.at, c.owner
FROM sale x, ctx c WHERE x.i BETWEEN 4 AND 11;

INSERT INTO job_step (id, tenant_id, job_id, position, title, details, type, prompt, before_payment, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), j.tenant_id, j.id, e.n - 1, e.step ->> 'title', e.step ->> 'details', e.step ->> 'type', e.step ->> 'prompt', (e.step ->> 'beforePayment')::boolean, j.created_at, j.created_by, now(), j.created_by
FROM job j JOIN sale x ON x.id = j.payment_id
CROSS JOIN LATERAL jsonb_array_elements(x.terms -> 'steps') WITH ORDINALITY AS e(step, n);

INSERT INTO task_type (id, tenant_id, title, kind, fields, actions, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, v.title, v.kind, v.fields::jsonb, v.actions::jsonb, now(), c.owner, now(), c.owner
FROM ctx c, (VALUES
    ('Cold calling', 'LEAD_CALLING', '[]', '[{"name":"Send plan","behaviour":"SEND_PLAN"},{"name":"Take payment","behaviour":"TAKE_PAYMENT"}]'),
    ('Post an advert', 'GENERAL', '[{"label":"Page link","kind":"LINK","required":true}]', '[{"name":"Posted","behaviour":"LOG"}]')
) AS v(title, kind, fields, actions);

-- Position 0 is cold calling for telecallers; job work comes next, then ordinary tasks.
INSERT INTO task (id, tenant_id, membership_id, task_type_id, kind, title, details, fields, actions, due_date, position, status, job_work, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, t.id, 'LEAD_CALLING', 'Cold calling', 'Work through today''s list', t.fields, t.actions,
       c.today, 0, 'PENDING', false, now(), c.owner, now(), c.owner
FROM staff s, ctx c, task_type t WHERE s.caller AND t.kind = 'LEAD_CALLING';

-- Content made on the client's page: everything for jobs 1-6, all but the video for 7 and 8.
UPDATE job_step js SET completed_at = x.at + interval '2 hours', completed_by = x.seller_uid
FROM job j JOIN sale x ON x.id = j.payment_id
WHERE js.job_id = j.id AND js.type IN ('TEXT', 'IMAGE', 'VIDEO', 'WEBSITE')
  AND NOT (x.i IN (10, 11) AND js.type = 'VIDEO');

-- The campaigns that were given out, and the news story of the finished Premium job.
INSERT INTO task (id, tenant_id, membership_id, kind, title, details, fields, actions, due_date, position, status, job_work, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, 'GENERAL', left(js.title || ' - ' || j.title, 100),
       'Client: ' || l.phone || COALESCE(E'\n' || js.details, ''), '[]', '[]',
       c.today, row_number() OVER (PARTITION BY s.n ORDER BY x.i, js.position) - 1,
       CASE WHEN w.status = 'COMPLETED' THEN 'DONE' ELSE 'PENDING' END,
       true, now(), c.owner, now(), c.owner
FROM camp w
JOIN sale x ON x.i = 3 + w.job_no
JOIN job j ON j.payment_id = x.id
JOIN job_step js ON js.job_id = j.id
     AND (js.type = 'AD_CAMPAIGN' OR (js.type = 'GENERAL' AND w.status = 'COMPLETED'))
JOIN lead l ON l.id = x.lead_id
JOIN staff s ON s.n = w.staff_n
CROSS JOIN ctx c;

UPDATE job_step js SET task_id = t.id
FROM camp w, sale x, job j, lead l, task t, staff s
WHERE x.i = 3 + w.job_no AND j.payment_id = x.id AND js.job_id = j.id AND l.id = x.lead_id
  AND js.type IN ('AD_CAMPAIGN', 'GENERAL') AND s.n = w.staff_n AND t.membership_id = s.mid AND t.job_work
  AND t.title = left(js.title || ' - ' || j.title, 100) AND t.details LIKE 'Client: ' || l.phone || '%';

UPDATE job_step js SET completed_at = now(), completed_by = s.uid
FROM camp w, sale x, job j, staff s
WHERE x.i = 3 + w.job_no AND j.payment_id = x.id AND js.job_id = j.id AND s.n = w.staff_n
  AND js.type = 'AD_CAMPAIGN' AND w.status = 'COMPLETED';

-- Each campaign's history, oldest first. The ad budget is 30% of the price.
INSERT INTO campaign_update (id, tenant_id, step_id, status, spent, results, feedback, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, js.id, v.status, round(x.price * 0.30 * v.share), v.results, v.feedback,
       now() - make_interval(hours => v.hours_ago), s.uid, now(), s.uid
FROM camp w
JOIN sale x ON x.i = 3 + w.job_no
JOIN job j ON j.payment_id = x.id
JOIN job_step js ON js.job_id = j.id AND js.type = 'AD_CAMPAIGN'
JOIN staff s ON s.n = w.staff_n
CROSS JOIN ctx c
JOIN (VALUES
    ('RUNNING',   'RUNNING',   0.35, '1,200 people reached, 9 enquiries', NULL, 20),
    ('COMPLETED', 'RUNNING',   0.50, '3,400 people reached, 21 enquiries', 'Wants more enquiries from nearby areas', 72),
    ('COMPLETED', 'COMPLETED', 0.95, '7,900 people reached, 52 enquiries', 'Very happy, will renew next month', 6),
    ('PAUSED',    'RUNNING',   0.20, '800 people reached, 4 enquiries', NULL, 48),
    ('PAUSED',    'PAUSED',    0.25, NULL, 'Client asked to pause until the new stock arrives', 4)
) AS v(job_status, status, share, results, feedback, hours_ago) ON v.job_status = w.status;

-- A completed campaign fills in what the ad budget really cost, as the application does.
UPDATE job j SET actual_costs = jsonb_build_object('0', round(x.price * 0.30 * 0.95))
FROM camp w, sale x
WHERE x.i = 3 + w.job_no AND j.payment_id = x.id AND w.status = 'COMPLETED';

INSERT INTO task (id, tenant_id, membership_id, kind, title, details, fields, actions, due_date, position, status, job_work, incentive_amount, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, s.mid, 'GENERAL', p.title, p.details, '[]', '[]', c.today, taken.n + k,
       CASE WHEN (s.n + k) % 2 = 0 OR (s.n + k) % 5 = 0 THEN 'DONE' ELSE 'PENDING' END,
       false, p.incentive, now(), c.owner, now(), c.owner
FROM staff s
CROSS JOIN ctx c
CROSS JOIN LATERAL (SELECT count(*)::int AS n FROM task t WHERE t.membership_id = s.mid) taken
CROSS JOIN LATERAL generate_series(0, s.task_count - taken.n - 1) k
JOIN pool p ON p.job = s.job AND p.idx = (s.n + k) % p.size;

-- Some finished tasks are approved already; the rest wait for the owner.
UPDATE task t SET incentive_state = 'APPROVED' FROM staff s
WHERE t.membership_id = s.mid AND t.status = 'DONE' AND t.incentive_amount IS NOT NULL AND s.n % 2 = 1;

INSERT INTO incentive (id, tenant_id, membership_id, task_id, amount, earned_on, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), t.tenant_id, t.membership_id, t.id, t.incentive_amount, t.due_date, now(), t.created_by, now(), t.created_by
FROM task t WHERE t.incentive_state = 'APPROVED';

INSERT INTO task_history (id, tenant_id, task_id, type, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), t.tenant_id, t.id, 'ASSIGNED', now() - interval '2 minutes', t.created_by, now(), t.created_by FROM task t;

INSERT INTO task_history (id, tenant_id, task_id, type, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), t.tenant_id, t.id, 'DONE', now() - interval '1 minute', s.uid, now(), s.uid
FROM task t JOIN staff s ON s.mid = t.membership_id WHERE t.status = 'DONE';

-- Today's calling list for each telecaller, partly done -----------------------------------------

INSERT INTO lead_task (id, tenant_id, lead_id, membership_id, type, kind, state, due_date, task_id, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, l.id, s.mid, 'CALL',
       CASE WHEN l.next_follow_up_date IS NULL THEN 'NEW' ELSE 'FOLLOW_UP' END,
       CASE WHEN st.name IN ('Interested', 'Follow-up') AND l.rn % 4 <> 0 THEN 'DONE' ELSE 'PENDING' END,
       c.today, t.id, now() - interval '1 hour', c.owner, now(), c.owner
FROM staff s
CROSS JOIN ctx c
JOIN task t ON t.membership_id = s.mid AND t.kind = 'LEAD_CALLING'
CROSS JOIN LATERAL (
    SELECT x.*, row_number() OVER () AS rn FROM (
        SELECT ld.* FROM lead ld JOIN st o ON o.id = ld.status_id
        WHERE ld.assigned_membership_id = s.mid AND o.category = 'OPEN' AND NOT ld.needs_review
        ORDER BY ld.phone LIMIT 24 + s.n
    ) x
) l
JOIN st ON st.id = l.status_id;

INSERT INTO lead_activity (id, tenant_id, lead_id, type, outcome, status_id, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), lt.tenant_id, lt.lead_id, 'CALL', 'CONNECTED', l.status_id,
       now() - make_interval(mins => (row_number() OVER (ORDER BY lt.lead_id))::int % 90 + 2), s.uid, now(), s.uid
FROM lead_task lt JOIN lead l ON l.id = lt.lead_id JOIN staff s ON s.mid = lt.membership_id, ctx c
WHERE lt.due_date = c.today AND lt.state = 'DONE' AND lt.task_id IS NOT NULL;

-- Samples under way: each telecaller has one interested client who has not paid yet.
INSERT INTO job (id, tenant_id, lead_id, title, business_details, language, actual_costs, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, l.id, 'Sample', 'Sweet shop in Navrangpura. Open every day. Festival boxes to order.', 'Gujarati', '{}',
       now() - interval '1 day', s.uid, now(), s.uid
FROM staff s
CROSS JOIN ctx c
CROSS JOIN LATERAL (
    SELECT ld.id FROM lead ld JOIN st o ON o.id = ld.status_id
    WHERE ld.assigned_membership_id = s.mid AND o.name = 'Interested' AND NOT ld.needs_review
    ORDER BY ld.phone LIMIT 1
) l
WHERE s.caller;

-- The three payments waiting for the owner have their samples too.
INSERT INTO job (id, tenant_id, lead_id, title, business_details, language, actual_costs, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), c.tenant, x.lead_id, 'Sample', 'Family restaurant near the bus stand. Lunch thali and party orders.', 'Gujarati', '{}',
       x.at - interval '1 day', x.seller_uid, now(), x.seller_uid
FROM sale x, ctx c WHERE x.status = 'REPORTED';

INSERT INTO job_step (id, tenant_id, job_id, position, title, details, type, prompt, before_payment, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), j.tenant_id, j.id, v.n - 1, v.name, v.instructions, v.type, v.prompt, true, j.created_at, j.created_by, now(), j.created_by
FROM job j, svc v WHERE j.payment_id IS NULL AND v.before_payment;

UPDATE job j SET business_details = 'Family business in Ahmedabad. Wants more customers from the neighbourhood.', language = 'Gujarati'
WHERE j.payment_id IS NOT NULL AND j.tenant_id = (SELECT tenant FROM ctx);

-- Text: a first draft, and a second one that the client approved. Clients who have not paid and are
-- still deciding (those of even-numbered telecallers have decided) only have the draft.
INSERT INTO job_step_version (id, tenant_id, step_id, number, content, approved_at, approved_by, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), p.tenant_id, p.id, v.number, v.content,
       CASE WHEN v.number = 2 THEN p.created_at + interval '1 hour' END,
       CASE WHEN v.number = 2 THEN p.created_by END,
       p.created_at + make_interval(mins => v.number * 20), p.created_by, now(), p.created_by
FROM job_step p
JOIN job j ON j.id = p.job_id
JOIN lead l ON l.id = j.lead_id
LEFT JOIN staff s ON s.mid = l.assigned_membership_id
CROSS JOIN ctx c
JOIN (VALUES
    (1, E'Quality you can trust\nVisit us today'),
    (2, E'Fresh every day, made with care\nSpecial offers this week\nOrder on WhatsApp')
) AS v(number, content)
  ON v.number = 1 OR j.payment_id IS NOT NULL OR j.business_details LIKE 'Family restaurant%' OR s.n % 2 = 0
WHERE j.tenant_id = c.tenant AND p.type = 'TEXT';

UPDATE job_step p SET completed_at = v.approved_at, completed_by = v.approved_by
FROM job_step_version v
WHERE v.step_id = p.id AND v.approved_at IS NOT NULL AND p.completed_at IS NULL;

UPDATE job_step p SET completed_at = text.completed_at + interval '30 minutes', completed_by = text.completed_by
FROM job_step text
WHERE p.job_id = text.job_id AND text.type = 'TEXT' AND text.completed_at IS NOT NULL
  AND p.type = 'IMAGE' AND p.completed_at IS NULL;

-- File names and website links for whatever is finished. The files themselves are not on this
-- computer, so the screens show "Not found on this PC" until one is saved.
INSERT INTO job_step_version (id, tenant_id, step_id, number, content, file_name, file_size, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), p.tenant_id, p.id, 1,
       CASE WHEN p.type = 'WEBSITE' THEN 'https://example.com/shop-' || right(l.phone, 4) END,
       CASE WHEN p.type <> 'WEBSITE' THEN
           cu.display_name || ' (' || right(l.phone, 4) || ')/' || p.title || '/' || to_char(p.completed_at, 'YYYY-MM-DD') || '/'
           || lower(p.type) || '-v1' || CASE WHEN p.type = 'IMAGE' THEN '.png' ELSE '.mp4' END END,
       CASE p.type WHEN 'IMAGE' THEN 845000 WHEN 'VIDEO' THEN 6200000 END,
       p.completed_at, p.completed_by, now(), p.completed_by
FROM job_step p
JOIN job j ON j.id = p.job_id
JOIN lead l ON l.id = j.lead_id
JOIN customer cu ON cu.id = l.customer_id
CROSS JOIN ctx c
WHERE j.tenant_id = c.tenant AND p.type IN ('IMAGE', 'VIDEO', 'WEBSITE') AND p.completed_at IS NOT NULL;

DROP TABLE ctx, staff, person, st, svc, pln, sale, pool, camp;
