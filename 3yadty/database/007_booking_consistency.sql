-- 3yadty staging | Booking cancellation consistency. Apply on Staging after 006.
-- Single transaction. No user data is deleted or rewritten by this migration.
begin;

-- 1) Prerequisites: latest booking/queue functions from 001-005 and baseline notifications.
do $guard$
begin
  if to_regprocedure('public.booking_windows_v3(bigint,uuid)') is null
    or to_regprocedure('public.patient_booking_slots_v2(bigint)') is null
    or to_regprocedure('public.book_patient_window_v2(bigint,date,text,text,text)') is null
    or to_regprocedure('public.save_clinic_visit_v3(date,text,text,text,numeric,text,uuid,uuid)') is null
    or to_regprocedure('public.change_booking_status(text,text)') is null
    or to_regprocedure('public.booking_queue_info(text)') is null
    or to_regprocedure('public.queue_check_in(text)') is null
    or to_regprocedure('public.queue_next(text)') is null
    or to_regprocedure('public.queue_block(bigint)') is null
    or to_regprocedure('public.notify_booking_change()') is null
    or to_regprocedure('auth.uid()') is null
    or to_regclass('public.appointments') is null
    or to_regclass('public.profiles') is null
    or to_regclass('public.account_notifications') is null
    or not exists (select from information_schema.columns
      where table_schema='public' and table_name='appointments' and column_name='checked_in_at')
    or not exists (select from information_schema.columns
      where table_schema='public' and table_name='appointments' and column_name='skip_reason')
    or not exists (select from information_schema.columns
      where table_schema='public' and table_name='appointments' and column_name='started_at')
    or not exists (select from information_schema.columns
      where table_schema='public' and table_name='appointments' and column_name='queue_position')
    or not exists (select from pg_trigger
      where tgrelid='public.appointments'::regclass and tgname='booking_notification' and not tgisinternal)
  then
    raise exception 'Expected migrations 001-005 and baseline booking_notification trigger before 007';
  end if;
end $guard$;

-- 2) Optional server-owned cancellation audit columns (old rows stay null).
alter table public.appointments
  add column if not exists cancelled_at timestamptz,
  add column if not exists cancelled_by uuid,
  add column if not exists cancelled_by_role text,
  add column if not exists cancellation_reason text;

do $constraints$
begin
  if not exists (select from pg_constraint where conrelid='public.appointments'::regclass
      and conname='appointments_cancel_reason_check') then
    alter table public.appointments add constraint appointments_cancel_reason_check check (
      cancellation_reason is null
      or (cancellation_reason = regexp_replace(cancellation_reason, '^[[:space:]]+|[[:space:]]+$', '', 'g')
          and char_length(cancellation_reason) between 1 and 300)
    );
  end if;
  if not exists (select from pg_constraint where conrelid='public.appointments'::regclass
      and conname='appointments_cancelled_by_role_check') then
    alter table public.appointments add constraint appointments_cancelled_by_role_check check (
      cancelled_by_role is null or cancelled_by_role in ('patient','clinic')
    );
  end if;
  if not exists (select from pg_constraint where conrelid='public.appointments'::regclass
      and conname='appointments_clinic_cancel_reason_check') then
    alter table public.appointments add constraint appointments_clinic_cancel_reason_check check (
      cancelled_by_role is distinct from 'clinic' or cancellation_reason is not null
    );
  end if;
  if not exists (select from pg_constraint where conrelid='public.appointments'::regclass
      and conname='appointments_cancel_state_check') then
    alter table public.appointments add constraint appointments_cancel_state_check check (
      status = 'cancelled'
      or (cancelled_at is null and cancelled_by is null
          and cancelled_by_role is null and cancellation_reason is null)
    );
  end if;
end $constraints$;

create index if not exists appointments_cancelled_lookup_idx
  on public.appointments(clinic_id, appointment_date) where status = 'cancelled';

-- 3) Server-side cancellation eligibility and mutation. The actor role is derived from
--    auth.uid() on the server; the clinic must always supply a real non-empty reason.
create or replace function public.cancel_booking_v1(
  p_reference text,
  p_reason text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_clinic public.clinics%rowtype;
  v_clinic_id bigint;
  b public.appointments%rowtype;
  v_role text;
  v_reason text;
  v_allowed boolean := false;
begin
  if v_uid is null then raise exception 'Authentication required'; end if;
  if p_reference is null or btrim(p_reference) = '' then
    raise exception 'Booking not found';
  end if;

  select a.clinic_id into v_clinic_id from public.appointments a
    where a.reference = btrim(p_reference);
  if v_clinic_id is null then raise exception 'Booking not found'; end if;

  -- Same lock order as booking creation and queue mutations: clinic first, then booking.
  select * into v_clinic from public.clinics where id = v_clinic_id for update;
  if v_clinic.id is null then raise exception 'Booking not found'; end if;
  select * into b from public.appointments
    where reference = btrim(p_reference) and clinic_id = v_clinic_id for update;
  if b.id is null then raise exception 'Booking not found'; end if;

  if v_clinic.owner_id = v_uid then
    v_role := 'clinic';
  elsif b.patient_profile_id = v_uid then
    v_role := 'patient';
  else
    raise exception 'Booking not found';
  end if;

  -- Eligibility is derived from the actual attendance/start/skip fields, not status name alone.
  if v_role = 'patient' then
    v_allowed := (
      (b.status in ('pending','confirmed') and b.checked_in_at is null and b.started_at is null)
      or (b.status = 'skipped' and b.skip_reason = 'absent'
          and b.checked_in_at is null and b.started_at is null)
    );
  else
    v_allowed := (
      (b.status in ('pending','confirmed') and b.checked_in_at is null and b.started_at is null)
      or (b.status = 'skipped' and b.skip_reason = 'absent'
          and b.checked_in_at is null and b.started_at is null)
      or (b.status = 'checked_in' and b.checked_in_at is not null and b.started_at is null)
      or (b.status = 'skipped' and b.skip_reason = 'manual'
          and b.checked_in_at is not null and b.started_at is null)
    );
  end if;
  if v_allowed is not true then raise exception 'Cancellation not permitted'; end if;

  v_reason := nullif(regexp_replace(coalesce(p_reason, ''), '^[[:space:]]+|[[:space:]]+$', '', 'g'), '');
  if v_reason is not null and char_length(v_reason) > 300 then
    raise exception 'Cancellation reason too long';
  end if;
  if v_role = 'clinic' and v_reason is null then
    raise exception 'Cancellation reason required';
  end if;

  perform set_config('app.cancel_booking_id', b.id::text, true);
  update public.appointments
    set status = 'cancelled',
        cancelled_at = now(),
        cancelled_by = v_uid,
        cancelled_by_role = v_role,
        cancellation_reason = v_reason
    where id = b.id
    returning * into b;
  perform set_config('app.cancel_booking_id', '', true);

  return jsonb_build_object(
    'id', b.id,
    'reference', b.reference,
    'clinic_id', b.clinic_id,
    'appointment_date', b.appointment_date,
    'period_id', b.period_id,
    'queue_number', b.queue_number,
    'status', b.status,
    'cancelled_at', b.cancelled_at,
    'cancelled_by', b.cancelled_by,
    'cancelled_by_role', b.cancelled_by_role,
    'cancellation_reason', b.cancellation_reason
  );
end $$;

-- 4) Direct updates/triggers/tools cannot write cancellation state, renumber/delete a
--    cancelled booking, or undo a cancellation.
create or replace function public.appointments_guard_cancellation()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_rpc boolean;
begin
  if tg_op = 'INSERT' then
    if new.status = 'cancelled'
      or new.cancelled_at is not null
      or new.cancelled_by is not null
      or new.cancelled_by_role is not null
      or new.cancellation_reason is not null then
      raise exception 'Use cancel_booking_v1';
    end if;
    return new;
  end if;

  if tg_op = 'DELETE' then
    if old.status = 'cancelled' then raise exception 'Cancelled booking is final'; end if;
    return old;
  end if;

  if old.status = 'cancelled' then
    if to_jsonb(new) is distinct from to_jsonb(old) then
      raise exception 'Cancelled booking is final';
    end if;
    return new;
  end if;

  if new.status = 'cancelled'
    or new.cancelled_at is distinct from old.cancelled_at
    or new.cancelled_by is distinct from old.cancelled_by
    or new.cancelled_by_role is distinct from old.cancelled_by_role
    or new.cancellation_reason is distinct from old.cancellation_reason then
    -- Only the reviewed security-definer RPC may write cancellation state.
    -- The transaction-local marker alone is not trusted: the caller's
    -- effective role must be the owner of cancel_booking_v1.
    select (current_user = pg_get_userbyid(p.proowner))
      and coalesce(current_setting('app.cancel_booking_id', true), '') = old.id::text
      into v_rpc
      from pg_proc p
      where p.oid = 'public.cancel_booking_v1(text,text)'::regprocedure;
    if not coalesce(v_rpc, false) then
      raise exception 'Use cancel_booking_v1';
    end if;
  end if;
  return new;
end $$;

drop trigger if exists appointments_guard_cancellation on public.appointments;
create trigger appointments_guard_cancellation
  before insert or update or delete on public.appointments
  for each row execute function public.appointments_guard_cancellation();

-- 5) Legacy status RPC keeps every other queue transition, but cancellation goes through
--    the unified rules. The legacy 2-argument owner cancellation has no reason argument,
--    so it is rejected by cancel_booking_v1 without a reason.
create or replace function public.change_booking_status(p_reference text, p_action text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_user uuid := auth.uid();
  v_clinic_id bigint;
  v_owner uuid;
  b public.appointments%rowtype;
  v_today date := public.queue_now()::date;
  pos numeric;
begin
  if v_user is null then raise exception 'Authentication required'; end if;
  if p_action = 'cancelled' then
    perform public.cancel_booking_v1(p_reference, null);
    return;
  end if;

  select a.clinic_id into v_clinic_id from public.appointments a join public.clinics c on c.id=a.clinic_id
    where a.reference=p_reference and (a.patient_profile_id=v_user or c.owner_id=v_user);
  if v_clinic_id is null then raise exception 'Booking not found'; end if;
  select owner_id into v_owner from public.clinics where id=v_clinic_id for update;
  select * into b from public.appointments where reference=p_reference and clinic_id=v_clinic_id for update;
  if v_owner is distinct from v_user then
    raise exception 'Not permitted';
  elsif p_action = 'confirmed' and b.status = 'pending' then
    update public.appointments set status = 'confirmed' where id = b.id;
  elsif p_action = 'checked_in' then perform public.queue_check_in(p_reference);
  elsif p_action = 'in_progress' then perform public.queue_call(p_reference);
  elsif p_action = 'completed' and b.status = 'in_progress' then
    update public.appointments set status = 'completed', completed_at = now() where id = b.id;
  elsif p_action = 'skipped' and b.status in ('pending','confirmed','checked_in','in_progress')
    and b.appointment_date = v_today then
    update public.appointments set status = 'skipped', skipped_at = now(),
      skip_reason = case when b.status in ('pending','confirmed') then 'absent' else 'manual' end
    where id = b.id;
  elsif p_action = 'postpone' and b.status = 'checked_in' and b.appointment_date = v_today then
    select max(coalesce(queue_position, queue_number)) + 0.5 into pos from public.appointments
      where clinic_id = v_clinic_id and appointment_date = v_today and period_id = b.period_id;
    update public.appointments set queue_position = pos where id = b.id;
  else
    raise exception 'Invalid status transition';
  end if;
end $$;

-- 6) Cancellation notification: keep the baseline notify_booking_change() untouched for
--    all existing transitions, skip it only for a real cancellation, and send exactly one
--    cancellation notification to the other linked party with an account. The reason is
--    never copied into notifications. Self-cancellation never notifies the actor, and a
--    manual booking without a linked patient account notifies no patient.
create or replace function public.notify_booking_cancellation()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid;
  v_role text;
  v_recipient uuid;
begin
  if new.status <> 'cancelled' or old.status = 'cancelled' then
    return new;
  end if;

  select c.owner_id into v_owner from public.clinics c where c.id = new.clinic_id;
  v_role := coalesce(
    new.cancelled_by_role,
    case
      when new.cancelled_by is not null and new.cancelled_by = v_owner then 'clinic'
      when new.cancelled_by is not null and new.cancelled_by = new.patient_profile_id then 'patient'
      else null
    end
  );

  if v_role = 'patient' then
    v_recipient := v_owner;
  elsif v_role = 'clinic' then
    v_recipient := new.patient_profile_id;
  else
    return new;
  end if;

  if v_recipient is null or v_recipient is not distinct from new.cancelled_by then
    return new;
  end if;
  -- account_notifications references profiles(id); only linked accounts get a row.
  if not exists (select 1 from public.profiles p where p.id = v_recipient) then
    return new;
  end if;

  insert into public.account_notifications(recipient_id, kind, title, message, is_read)
  values (
    v_recipient,
    'cancelled',
    'تم إلغاء الحجز',
    'تم إلغاء الحجز رقم ' || new.queue_number || ' بتاريخ ' || new.appointment_date
      || ' - المرجع ' || new.reference,
    false
  );
  return new;
end $$;

-- Keep baseline notification behavior for inserts and every non-cancellation
-- status/queue change, while cancellation uses the single-recipient trigger below.
drop trigger if exists appointments_cancel_notification on public.appointments;
drop trigger if exists booking_notification on public.appointments;
drop trigger if exists booking_notification_insert on public.appointments;
create trigger booking_notification_insert
  after insert on public.appointments
  for each row execute function public.notify_booking_change();
create trigger booking_notification
  after update of status, queue_number on public.appointments
  for each row
  when (new.status is distinct from 'cancelled')
  execute function public.notify_booking_change();
create trigger appointments_cancel_notification
  after update of status on public.appointments
  for each row
  when (new.status = 'cancelled' and old.status is distinct from 'cancelled')
  execute function public.notify_booking_cancellation();

-- 7) RLS/GRANT: cancellation reason is readable only by the booking owner and clinic.
--    Clients still cannot invoke trigger helpers or the new internal notification helper.
alter table public.appointments enable row level security;
do $policy$
begin
  if not exists (select from pg_policies where schemaname='public' and tablename='appointments'
      and policyname='appointments_cancel_private_read') then
    create policy appointments_cancel_private_read on public.appointments
      as restrictive for select to authenticated
      using (
        patient_profile_id = auth.uid()
        or clinic_id in (select c.id from public.clinics c where c.owner_id = auth.uid())
      );
  end if;
end $policy$;

revoke all on function public.cancel_booking_v1(text,text) from public, anon, authenticated;
grant execute on function public.cancel_booking_v1(text,text) to authenticated;
revoke all on function public.appointments_guard_cancellation() from public, anon, authenticated;
revoke all on function public.notify_booking_cancellation() from public, anon, authenticated;
revoke all on function public.change_booking_status(text,text) from public, anon, authenticated;
grant execute on function public.change_booking_status(text,text) to authenticated;

-- Bind the displayed price to the same clinic row used by the standard booking RPC.
create or replace function public.book_quoted_window_v1(
  p_clinic_id bigint, p_date date, p_window text, p_name text, p_notes text, p_price numeric
) returns public.appointments language plpgsql security definer set search_path='' as $$
declare actual numeric;
begin
  if not exists(select from public.profiles where id=auth.uid() and role='patient')
    then raise exception 'Patient account required'; end if;
  select price into actual from public.clinics where id=p_clinic_id for update;
  if not found or actual is distinct from p_price then raise exception 'Quote changed'; end if;
  return public.book_patient_window_v2(p_clinic_id,p_date,p_window,p_name,p_notes);
end $$;
revoke all on function public.book_quoted_window_v1(bigint,date,text,text,text,numeric) from public,anon;
grant execute on function public.book_quoted_window_v1(bigint,date,text,text,text,numeric) to authenticated;

-- Keep an absent skipped appointment on the patient's calendar until cancellation.
do $windows$
declare def text := pg_get_functiondef('public.booking_windows_v3(bigint,uuid)'::regprocedure);
begin
  if position('/* active_absence */' in def)=0 then
    if position('a.patient_profile_id=auth.uid() and a.status not in' in def)=0 then
      raise exception 'Unexpected booking_windows_v3 definition';
    end if;
    execute replace(def, 'a.patient_profile_id=auth.uid() and a.status not in',
      '/* active_absence */ (a.patient_profile_id=auth.uid() and a.status=''skipped'' and a.skip_reason is not null) or a.patient_profile_id=auth.uid() and a.status not in');
  end if;
end $windows$;

-- 8) Internal verification before COMMIT: fail loudly if anything is incomplete.
do $verify$
declare
  missing text;
begin
  select string_agg(x.name, ', ') into missing from (values
    ('cancelled_at'), ('cancelled_by'), ('cancelled_by_role'), ('cancellation_reason')
  ) x(name)
  where not exists (select from information_schema.columns
    where table_schema='public' and table_name='appointments' and column_name=x.name);
  if not has_function_privilege('authenticated','public.book_quoted_window_v1(bigint,date,text,text,text,numeric)','EXECUTE')
    or has_function_privilege('anon','public.book_quoted_window_v1(bigint,date,text,text,text,numeric)','EXECUTE')
    then raise exception 'Unexpected quote RPC privileges'; end if;
  if missing is not null then raise exception 'Missing cancellation columns: %', missing; end if;

  if to_regprocedure('public.cancel_booking_v1(text,text)') is null then
    raise exception 'Missing cancel_booking_v1(text,text)';
  end if;
  if to_regprocedure('public.appointments_guard_cancellation()') is null
    or to_regprocedure('public.notify_booking_cancellation()') is null
    or to_regprocedure('public.notify_booking_change()') is null then
    raise exception 'Missing cancellation trigger function';
  end if;
  if not has_function_privilege('authenticated', 'public.cancel_booking_v1(text,text)', 'EXECUTE')
    or has_function_privilege('anon', 'public.cancel_booking_v1(text,text)', 'EXECUTE')
    or has_function_privilege('authenticated', 'public.appointments_guard_cancellation()', 'EXECUTE')
    or has_function_privilege('authenticated', 'public.notify_booking_cancellation()', 'EXECUTE')
    or not has_function_privilege('authenticated', 'public.change_booking_status(text,text)', 'EXECUTE')
    or has_function_privilege('anon', 'public.change_booking_status(text,text)', 'EXECUTE') then
    raise exception 'Unexpected cancellation function privileges';
  end if;
  if (select count(*) from pg_trigger
      where tgrelid='public.appointments'::regclass
        and tgname in ('appointments_guard_cancellation','booking_notification','booking_notification_insert','appointments_cancel_notification')
        and tgenabled='O' and not tgisinternal) <> 4 then
    raise exception 'Cancellation/notification triggers are not all enabled';
  end if;
  if not exists (select from pg_policies where schemaname='public' and tablename='appointments'
      and policyname='appointments_cancel_private_read' and permissive='RESTRICTIVE') then
    raise exception 'Missing restrictive cancellation read policy';
  end if;
  if to_regclass('public.appointments_cancelled_lookup_idx') is null
    or not exists (select from pg_index i join pg_attribute a on a.attrelid=i.indrelid and a.attnum=any(i.indkey)
      where i.indrelid='public.appointments'::regclass and i.indisunique and a.attname='reference')
    or not exists (select from pg_index i join pg_attribute a on a.attrelid=i.indrelid and a.attnum=any(i.indkey)
      where i.indrelid='public.appointments'::regclass and i.indisunique and a.attname='queue_number') then
    raise exception 'Missing required booking/cancellation index';
  end if;
  if (select count(*) from pg_constraint where conrelid='public.appointments'::regclass
      and conname in ('appointments_cancel_reason_check','appointments_cancelled_by_role_check',
        'appointments_clinic_cancel_reason_check','appointments_cancel_state_check')) <> 4 then
    raise exception 'Missing cancellation constraints';
  end if;
end $verify$;

commit;

-- Readable result after COMMIT (expected: every column is true, one row).
select
  true as booking_cancellation_ready,
  to_regprocedure('public.book_quoted_window_v1(bigint,date,text,text,text,numeric)') is not null as quote_ready,
  (select count(*) = 4 from information_schema.columns
     where table_schema='public' and table_name='appointments'
       and column_name in ('cancelled_at','cancelled_by','cancelled_by_role','cancellation_reason'))
    as cancellation_columns_ready,
  (to_regprocedure('public.cancel_booking_v1(text,text)') is not null) as cancel_rpc_ready,
  (has_function_privilege('authenticated', 'public.cancel_booking_v1(text,text)', 'EXECUTE')
    and not has_function_privilege('anon', 'public.cancel_booking_v1(text,text)', 'EXECUTE')
    and not has_function_privilege('authenticated', 'public.appointments_guard_cancellation()', 'EXECUTE')
    and not has_function_privilege('authenticated', 'public.notify_booking_cancellation()', 'EXECUTE'))
    as grants_ready,
  (select count(*) = 4 from pg_trigger
     where tgrelid='public.appointments'::regclass
       and tgname in ('appointments_guard_cancellation','booking_notification','booking_notification_insert','appointments_cancel_notification')
       and tgenabled='O' and not tgisinternal) as triggers_ready,
  (to_regclass('public.appointments_cancelled_lookup_idx') is not null) as indexes_ready,
  (select count(*) = 4 from pg_constraint
     where conrelid='public.appointments'::regclass
       and conname in ('appointments_cancel_reason_check','appointments_cancelled_by_role_check',
         'appointments_clinic_cancel_reason_check','appointments_cancel_state_check'))
    as constraints_ready,
  exists(select from pg_policies where schemaname='public' and tablename='appointments'
    and policyname='appointments_cancel_private_read' and permissive='RESTRICTIVE')
    as cancellation_privacy_ready;
