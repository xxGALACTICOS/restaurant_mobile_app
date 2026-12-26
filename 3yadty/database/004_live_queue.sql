-- 3yadty staging | Live queue (policy A). Apply after 003. queue_number and reference never change here.
begin;

alter table public.clinic_settings add column if not exists late_penalty_turns integer not null default 5
  check (late_penalty_turns >= 0);
alter table public.appointments
  add column if not exists checked_in_at timestamptz,
  add column if not exists skipped_at timestamptz,
  add column if not exists skip_reason text check (skip_reason in ('absent','manual')),
  add column if not exists queue_position numeric,
  add column if not exists applied_penalty integer;
alter table public.appointments drop constraint appointments_status_check;
alter table public.appointments add constraint appointments_status_check check (status in
  ('pending','confirmed','checked_in','in_progress','completed','skipped','cancelled','no_show'));
update public.appointments set checked_in_at=created_at where status='checked_in' and checked_in_at is null;

create or replace function public.queue_now() returns timestamp language sql stable set search_path='' as
$$ select statement_timestamp() at time zone 'Africa/Cairo' $$;

-- Legacy ids use the hours hard-coded in create_clinic_booking. Anything else is unknown (manual review).
create or replace function public.queue_window(p text, out lo time, out hi time) language plpgsql immutable set search_path='' as $$
begin
  if p ~ '^[0-2][0-9]:[0-5][0-9]-[0-2][0-9]:[0-5][0-9]$' then lo:=split_part(p,'-',1)::time; hi:=split_part(p,'-',2)::time;
  elsif p='evening' then lo:='08:00'; hi:='18:00';
  elsif p='night' then lo:='18:30'; hi:='22:00';
  end if;
end $$;

create or replace function public.queue_owner_clinic() returns bigint language plpgsql security definer set search_path='' as $$
declare cid bigint;
begin
  select id into cid from public.clinics where owner_id=auth.uid() for update;
  if cid is null then raise exception 'Clinic required'; end if;
  return cid;
end $$;

create or replace function public.queue_block(cid bigint) returns text language sql stable security definer set search_path='' as $$
  select case
    when exists(select 1 from public.clinic_settings where clinic_id=cid
      and (temporary_closure or public.queue_now()::date = any(holidays))) then 'closed'
    when exists(select 1 from public.working_hours where clinic_id=cid
      and weekday=(extract(dow from public.queue_now())::int+1)%7
      and public.queue_now()::time >= pause_start and public.queue_now()::time < pause_end) then 'break'
  end
$$;

-- First present patient of the window that is open now.
create or replace function public.queue_pick(cid bigint) returns text language sql stable security definer set search_path='' as $$
  select a.reference from public.appointments a cross join lateral public.queue_window(a.period_id) w
  where a.clinic_id=cid and a.appointment_date=public.queue_now()::date and a.status='checked_in'
    and public.queue_now()::time >= w.lo and public.queue_now()::time < w.hi
  order by w.lo, coalesce(a.queue_position,a.queue_number), a.checked_in_at, a.queue_number limit 1
$$;

create or replace function public.queue_start(cid bigint, p_reference text, p_skip boolean) returns integer
language plpgsql security definer set search_path='' as $$
declare r public.appointments%rowtype; n integer := 0;
begin
  select * into r from public.appointments where clinic_id=cid and reference=p_reference for update;
  if p_skip then
    update public.appointments set status='skipped', skip_reason='absent', skipped_at=now()
    where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id
      and status in ('pending','confirmed')
      and coalesce(queue_position,queue_number) < coalesce(r.queue_position,r.queue_number);
    get diagnostics n = row_count;
  end if;
  update public.appointments set status='in_progress', started_at=now(), completed_at=null where id=r.id;
  return n;
end $$;

create or replace function public.queue_check_in(p_reference text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
  cid bigint := public.queue_owner_clinic();
  r public.appointments%rowtype;
  penalty integer; waiting integer; k integer; after_pos numeric; next_pos numeric; late boolean; pos numeric;
begin
  select * into r from public.appointments where clinic_id=cid and reference=p_reference for update;
  if not found then raise exception 'Booking not found'; end if;
  if r.status not in ('checked_in','in_progress') then
    if r.appointment_date <> public.queue_now()::date then raise exception 'Invalid status transition'; end if;
    if r.status in ('pending','confirmed') then
      update public.appointments set status='checked_in', checked_in_at=now() where id=r.id;
    elsif r.status='skipped' and r.skip_reason='manual' then
      select max(coalesce(queue_position,queue_number))+0.5 into pos from public.appointments
        where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id;
      update public.appointments set status='checked_in', checked_in_at=now(), queue_position=pos where id=r.id;
    elsif r.status='skipped' and r.skip_reason='absent' then
      select late_penalty_turns into penalty from public.clinic_settings where clinic_id=cid;
      penalty := coalesce(penalty,5);
      select count(*) into waiting from public.appointments
        where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and status='checked_in';
      k := least(penalty,waiting);
      if k=0 then
        select coalesce(max(coalesce(queue_position,queue_number)),0) into after_pos from public.appointments
          where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id
            and status in ('in_progress','completed');
      else
        select coalesce(queue_position,queue_number) into after_pos from public.appointments
          where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and status='checked_in'
          order by coalesce(queue_position,queue_number), checked_in_at offset k-1 limit 1;
      end if;
      -- Late patients who arrived earlier keep their place in front.
      loop
        select coalesce(queue_position,queue_number), applied_penalty is not null into next_pos, late
          from public.appointments
          where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and status='checked_in'
            and coalesce(queue_position,queue_number) > after_pos
          order by coalesce(queue_position,queue_number), checked_in_at limit 1;
        exit when not found or not late;
        after_pos := next_pos;
      end loop;
      select min(coalesce(queue_position,queue_number)) into next_pos from public.appointments
        where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and id<>r.id
          and status not in ('cancelled','skipped','no_show') and coalesce(queue_position,queue_number) > after_pos;
      pos := coalesce((after_pos+next_pos)/2, after_pos+0.5);
      update public.appointments set status='checked_in', checked_in_at=now(), queue_position=pos,
        applied_penalty=k where id=r.id;
    else
      raise exception 'Invalid status transition';
    end if;
    select * into r from public.appointments where id=r.id;
  end if;
  return jsonb_build_object('reference',r.reference,'status',r.status,'position',coalesce(r.queue_position,r.queue_number),
    'checked_in_at',r.checked_in_at,'late',r.applied_penalty is not null,'applied_penalty',r.applied_penalty);
end $$;

-- p_expected = the visit being finished, or null to start/resume. A stale or repeated request changes nothing.
create or replace function public.queue_next(p_expected text default null) returns jsonb
language plpgsql security definer set search_path='' as $$
declare cid bigint := public.queue_owner_clinic(); cur text; nxt text; why text; n integer := 0;
begin
  select reference into cur from public.appointments where clinic_id=cid and status='in_progress' for update;
  if p_expected is not null then
    if cur is distinct from p_expected then
      return jsonb_build_object('finished',null,'next',cur,'skipped',0,'reason','stale');
    end if;
    update public.appointments set status='completed', completed_at=now() where reference=cur;
  elsif cur is not null then
    return jsonb_build_object('finished',null,'next',cur,'skipped',0,'reason','busy');
  end if;
  why := public.queue_block(cid);
  if why is null then
    nxt := public.queue_pick(cid);
    if nxt is null then why := 'nobody_present'; else n := public.queue_start(cid,nxt,true); end if;
  end if;
  return jsonb_build_object('finished',p_expected,'next',nxt,'skipped',n,'reason',why);
end $$;

-- Call one specific patient: the next of the open window, or a leftover from an ended/unknown window.
create or replace function public.queue_call(p_reference text) returns void
language plpgsql security definer set search_path='' as $$
declare cid bigint := public.queue_owner_clinic(); r public.appointments%rowtype; w record;
begin
  select * into r from public.appointments where clinic_id=cid and reference=p_reference for update;
  if not found then raise exception 'Booking not found'; end if;
  if r.status='in_progress' then return; end if;
  if r.status<>'checked_in' or r.appointment_date<>public.queue_now()::date then raise exception 'Invalid status transition'; end if;
  if exists(select 1 from public.appointments where clinic_id=cid and status='in_progress') then raise exception 'Consultation in progress'; end if;
  if public.queue_block(cid) is not null then raise exception 'Queue paused'; end if;
  select * into w from public.queue_window(r.period_id);
  if w.lo is null or public.queue_now()::time >= w.hi then perform public.queue_start(cid,p_reference,false);
  elsif public.queue_pick(cid) = p_reference then perform public.queue_start(cid,p_reference,true);
  else raise exception 'Not next in queue';
  end if;
end $$;

create or replace function public.queue_close_window(p_date date, p_period text) returns integer
language plpgsql security definer set search_path='' as $$
declare cid bigint := public.queue_owner_clinic(); w record; n integer;
begin
  select * into w from public.queue_window(p_period);
  if not (p_date < public.queue_now()::date
      or (p_date = public.queue_now()::date and w.hi is not null and public.queue_now()::time >= w.hi)) then
    raise exception 'Window still open';
  end if;
  update public.appointments set status='no_show'
    where clinic_id=cid and appointment_date=p_date and period_id=p_period
      and (status in ('pending','confirmed') or (status='skipped' and skip_reason='absent'));
  get diagnostics n = row_count;
  return n;
end $$;

create or replace function public.queue_clinic_state() returns jsonb
language sql security definer set search_path='' as $$
  select coalesce(jsonb_agg(jsonb_build_object('reference',a.reference,'patient_name',a.patient_name,
    'queue_number',a.queue_number,'period_id',a.period_id,'status',a.status,
    'position',coalesce(a.queue_position,a.queue_number),'late',a.applied_penalty is not null,'skip_reason',a.skip_reason,
    'needs_review', a.status='checked_in' and (w.lo is null or public.queue_now()::time >= w.hi))
    order by w.lo nulls last, coalesce(a.queue_position,a.queue_number), a.checked_in_at),'[]'::jsonb)
  from public.appointments a cross join lateral public.queue_window(a.period_id) w
  where a.clinic_id=(select id from public.clinics where owner_id=auth.uid())
    and a.appointment_date=public.queue_now()::date and a.status<>'cancelled'
$$;

create or replace function public.booking_queue_info(p_reference text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare r public.appointments%rowtype; c public.appointments%rowtype; w record;
  avg_min integer; ahead integer; wait integer := -1; current_left integer := 0; to_start integer := 0;
begin
  select * into r from public.appointments where reference=p_reference and patient_profile_id=auth.uid();
  if r.id is null then raise exception 'Booking not found'; end if;
  select * into c from public.appointments where clinic_id=r.clinic_id and appointment_date=r.appointment_date and status='in_progress';
  select average_visit_minutes into avg_min from public.clinic_settings where clinic_id=r.clinic_id;
  avg_min := coalesce(avg_min,10);
  select count(*) into ahead from public.appointments a
    where a.clinic_id=r.clinic_id and a.appointment_date=r.appointment_date and a.period_id=r.period_id
      and a.status='checked_in' and a.id<>r.id
      and (coalesce(a.queue_position,a.queue_number), coalesce(a.checked_in_at,'infinity'))
        < (coalesce(r.queue_position,r.queue_number), coalesce(r.checked_in_at,'infinity'));
  select * into w from public.queue_window(r.period_id);
  if r.status in ('pending','confirmed','checked_in') and r.appointment_date=public.queue_now()::date
     and w.lo is not null and public.queue_now()::time < w.hi then
    if c.id is not null then
      current_left := greatest(0, avg_min - floor(extract(epoch from now()-c.started_at)/60)::int);
    end if;
    to_start := greatest(0, ceil(extract(epoch from w.lo - public.queue_now()::time)/60)::int);
    wait := greatest(current_left,to_start) + ahead*avg_min;
  end if;
  return jsonb_build_object('current',coalesce(c.queue_number,0),'ahead',ahead,'waiting_minutes',wait,
    'status',r.status,'queue_number',r.queue_number,'updated_at',now());
end $$;

create or replace function public.change_booking_status(p_reference text, p_action text) returns void
language plpgsql security definer set search_path='' as $$
declare v_user uuid := auth.uid(); v_clinic_id bigint; v_owner uuid; b public.appointments%rowtype;
  v_today date := public.queue_now()::date; pos numeric;
begin
  if v_user is null then raise exception 'Authentication required'; end if;
  select a.clinic_id into v_clinic_id from public.appointments a join public.clinics c on c.id=a.clinic_id
    where a.reference=p_reference and (a.patient_profile_id=v_user or c.owner_id=v_user);
  if v_clinic_id is null then raise exception 'Booking not found'; end if;
  select owner_id into v_owner from public.clinics where id=v_clinic_id for update;
  select * into b from public.appointments where reference=p_reference and clinic_id=v_clinic_id for update;
  if v_owner <> v_user then
    if b.patient_profile_id is distinct from v_user or p_action <> 'cancelled' or b.status not in ('pending','confirmed')
      then raise exception 'Not permitted'; end if;
    update public.appointments set status='cancelled' where id=b.id;
  elsif p_action='checked_in' then perform public.queue_check_in(p_reference);
  elsif p_action='in_progress' then perform public.queue_call(p_reference);
  elsif p_action='confirmed' and b.status='pending' then update public.appointments set status='confirmed' where id=b.id;
  elsif p_action='completed' and b.status='in_progress' then
    update public.appointments set status='completed', completed_at=now() where id=b.id;
  elsif p_action='cancelled' and b.status in ('pending','confirmed','checked_in') then
    update public.appointments set status='cancelled' where id=b.id;
  elsif p_action='skipped' and b.status in ('pending','confirmed','checked_in','in_progress') and b.appointment_date=v_today then
    update public.appointments set status='skipped', skipped_at=now(),
      skip_reason=case when b.status in ('pending','confirmed') then 'absent' else 'manual' end where id=b.id;
  elsif p_action='postpone' and b.status='checked_in' and b.appointment_date=v_today then
    select max(coalesce(queue_position,queue_number))+0.5 into pos from public.appointments
      where clinic_id=v_clinic_id and appointment_date=v_today and period_id=b.period_id;
    update public.appointments set queue_position=pos where id=b.id;
  else raise exception 'Invalid status transition';
  end if;
end $$;

-- A skipped patient still holds a booking for that day.
create or replace function public.queue_block_duplicate() returns trigger language plpgsql security definer set search_path='' as $$
begin
  if exists(select 1 from public.appointments a where a.clinic_id=new.clinic_id and a.appointment_date=new.appointment_date
      and a.status='skipped' and a.skip_reason is not null
      and (a.clinic_patient_id=new.clinic_patient_id or a.patient_profile_id=new.patient_profile_id)) then
    raise exception 'Existing booking';
  end if;
  return new;
end $$;
drop trigger if exists queue_block_duplicate on public.appointments;
create trigger queue_block_duplicate before insert on public.appointments
  for each row execute function public.queue_block_duplicate();

create or replace function public.queue_reset_on_move() returns trigger language plpgsql set search_path='' as $$
begin
  if new.appointment_date is distinct from old.appointment_date or new.period_id is distinct from old.period_id then
    new.queue_position:=null; new.checked_in_at:=null; new.skipped_at:=null; new.skip_reason:=null; new.applied_penalty:=null;
  end if;
  return new;
end $$;
drop trigger if exists queue_reset_on_move on public.appointments;
create trigger queue_reset_on_move before update of appointment_date, period_id on public.appointments
  for each row execute function public.queue_reset_on_move();

-- A no_show visit no longer blocks another booking.
do $patch$
declare f regprocedure; def text; old_list text := '(''cancelled'',''completed'',''skipped'')';
begin
  foreach f in array array['public.booking_windows_v3(bigint,uuid)',
    'public.book_patient_window_v2(bigint,date,text,text,text)',
    'public.save_clinic_visit_v3(date,text,text,text,numeric,text,uuid,uuid)']::regprocedure[] loop
    def := pg_get_functiondef(f);
    if position(old_list in def)=0 then
      if position('''no_show''' in def)=0 then raise exception 'Unexpected definition of %', f; end if;
    else
      execute replace(def, old_list, '(''cancelled'',''completed'',''skipped'',''no_show'')');
    end if;
  end loop;
end $patch$;

revoke all on function public.queue_owner_clinic(), public.queue_block(bigint), public.queue_pick(bigint),
  public.queue_start(bigint,text,boolean) from public, anon, authenticated;
revoke all on function public.queue_check_in(text), public.queue_next(text), public.queue_call(text),
  public.queue_close_window(date,text), public.queue_clinic_state(), public.booking_queue_info(text),
  public.change_booking_status(text,text) from public, anon;
grant execute on function public.queue_check_in(text), public.queue_next(text), public.queue_call(text),
  public.queue_close_window(date,text), public.queue_clinic_state(), public.booking_queue_info(text),
  public.change_booking_status(text,text) to authenticated;
commit;

-- Check after applying (expect 2 rows, enabled O):
-- select tgname,tgenabled from pg_trigger where tgname in ('queue_block_duplicate','queue_reset_on_move');
