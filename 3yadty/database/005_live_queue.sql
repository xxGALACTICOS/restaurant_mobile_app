-- 3yadty staging only. Requires successful 004. No appointment data rewrite.
begin;
do $guard$
begin
  if to_regprocedure('public.queue_next(text)') is null
    or to_regprocedure('public.queue_check_in(text)') is null
    or to_regprocedure('public.queue_block(bigint)') is null
    or to_regprocedure('public.queue_clinic_state()') is null
    or not exists (select from information_schema.columns where table_schema='public'
      and table_name='clinic_settings' and column_name='late_penalty_turns')
  then raise exception 'Expected the 004 live queue migration on staging'; end if;
end $guard$;
create or replace function public.queue_window(p text, out lo time, out hi time) language plpgsql immutable set search_path='' as $$
begin
  if p ~ '^([01][0-9]|2[0-3]):[0-5][0-9]-([01][0-9]|2[0-3]):[0-5][0-9]$' then lo:=split_part(p,'-',1)::time; hi:=split_part(p,'-',2)::time;
    if hi<=lo then lo:=null; hi:=null; end if;
  elsif p='evening' then lo:='08:00'; hi:='18:00';
  elsif p='night' then lo:='18:30'; hi:='22:00';
  end if;
end $$;

create or replace function public.queue_block(cid bigint) returns text language sql stable security definer set search_path='' as $$
  select case
    when exists(select 1 from public.clinic_settings where clinic_id=cid
      and (not is_open or temporary_closure or public.queue_now()::date = any(holidays))) then 'closed'
    when exists(select 1 from public.working_hours where clinic_id=cid
      and weekday=(extract(dow from public.queue_now())::int+1)%7
      and not enabled) then 'closed'
    when exists(select 1 from public.working_hours where clinic_id=cid
      and weekday=(extract(dow from public.queue_now())::int+1)%7
      and public.queue_now()::time >= pause_start and public.queue_now()::time < pause_end) then 'break'
  end
$$;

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
        -- A postponed current visit may have a position above the remaining queue.
        select least(coalesce(min(coalesce(queue_position,queue_number)),1),1)-1 into after_pos
          from public.appointments where clinic_id=cid and appointment_date=r.appointment_date
            and period_id=r.period_id and status='checked_in';
      else
        select coalesce(queue_position,queue_number) into after_pos from public.appointments
          where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and status='checked_in'
          order by coalesce(queue_position,queue_number), checked_in_at offset k-1 limit 1;
      end if;
      -- Late patients who arrived earlier keep their place in front.
      loop
        select coalesce(queue_position,queue_number), applied_penalty=k into next_pos, late
          from public.appointments
          where clinic_id=cid and appointment_date=r.appointment_date and period_id=r.period_id and status='checked_in'
            and coalesce(queue_position,queue_number) > after_pos
          order by coalesce(queue_position,queue_number), checked_in_at limit 1;
        exit when not found or late is not true;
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
  -- Finish safely, then let the doctor choose which window to serve.
  if why is null and p_expected is not null and exists(
    select from public.appointments a cross join lateral public.queue_window(a.period_id) w
    where a.clinic_id=cid and a.appointment_date=public.queue_now()::date
      and a.status='checked_in' and (w.lo is null or public.queue_now()::time>=w.hi)
  ) then why:='review'; end if;
  if why is null then
    nxt := public.queue_pick(cid);
    if nxt is null then why := 'nobody_present'; else n := public.queue_start(cid,nxt,true); end if;
  end if;
  return jsonb_build_object('finished',p_expected,'next',nxt,'skipped',n,'reason',why);
end $$;

create or replace function public.queue_clinic_state() returns jsonb
language sql security definer set search_path='' as $$
  with own as materialized (select id,public.queue_block(id) as blocked from public.clinics where owner_id=auth.uid())
  select coalesce(jsonb_agg(jsonb_build_object('reference',a.reference,'patient_name',a.patient_name,
    'queue_number',a.queue_number,'period_id',a.period_id,'status',a.status,
    'position',coalesce(a.queue_position,a.queue_number),'late',a.applied_penalty is not null,'skip_reason',a.skip_reason,
    'visit_date',a.appointment_date,'blocked',own.blocked,
    'ended',coalesce(public.queue_now()::time>=w.hi,false),
    'eligible',own.blocked is null and public.queue_now()::time>=w.lo and public.queue_now()::time<w.hi,
    'needs_review', a.status='checked_in' and (w.lo is null or public.queue_now()::time >= w.hi))
    order by w.lo nulls last, coalesce(a.queue_position,a.queue_number), a.checked_in_at),'[]'::jsonb)
  from own join public.appointments a on a.clinic_id=own.id cross join lateral public.queue_window(a.period_id) w
  where (a.appointment_date=public.queue_now()::date or a.status='in_progress')
    and a.status not in ('cancelled','completed','no_show')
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
     and w.lo is not null and public.queue_now()::time < w.hi
     and public.queue_block(r.clinic_id) is null
     and (c.id is null or c.started_at is not null) then
    if c.id is not null then
      current_left := greatest(0, avg_min - floor(extract(epoch from now()-c.started_at)/60)::int);
    end if;
    to_start := greatest(0, ceil(extract(epoch from w.lo - public.queue_now()::time)/60)::int);
    wait := greatest(current_left,to_start) + ahead*avg_min;
  end if;
  return jsonb_build_object('current',coalesce(c.queue_number,0),'ahead',ahead,'waiting_minutes',wait,
    'status',r.status,'queue_number',r.queue_number,'updated_at',now());
end $$;

create or replace function public.queue_block_duplicate() returns trigger language plpgsql security definer set search_path='' as $$
begin
  if exists(select 1 from public.appointments a where a.clinic_id=new.clinic_id and a.appointment_date=new.appointment_date
      and a.id is distinct from new.id and a.status='skipped' and a.skip_reason is not null
      and (a.clinic_patient_id=new.clinic_patient_id or a.patient_profile_id=new.patient_profile_id
        or (a.phone=new.phone and a.patient_name=new.patient_name))) then
    raise exception 'Existing booking';
  end if;
  return new;
end $$;


drop trigger if exists queue_block_duplicate on public.appointments;
create trigger queue_block_duplicate before insert or update of appointment_date,clinic_patient_id,patient_profile_id,phone,patient_name
  on public.appointments for each row execute function public.queue_block_duplicate();
commit;
select public.queue_clinic_state() is not null as queue_ready,
  exists(select from pg_trigger where tgname='queue_block_duplicate' and tgenabled='O') as duplicate_guard;
