-- Rollback for 004. Keeps every booking and the new columns (unused afterwards).
begin;
update public.appointments set status='skipped' where status='no_show';
alter table public.appointments drop constraint appointments_status_check;
alter table public.appointments add constraint appointments_status_check check (status in
  ('pending','confirmed','checked_in','in_progress','completed','skipped','cancelled'));
drop trigger if exists queue_block_duplicate on public.appointments;
drop trigger if exists queue_reset_on_move on public.appointments;
do $patch$
declare f regprocedure;
begin
  foreach f in array array['public.booking_windows_v3(bigint,uuid)',
    'public.book_patient_window_v2(bigint,date,text,text,text)',
    'public.save_clinic_visit_v3(date,text,text,text,numeric,text,uuid,uuid)']::regprocedure[] loop
    execute replace(pg_get_functiondef(f), '(''cancelled'',''completed'',''skipped'',''no_show'')', '(''cancelled'',''completed'',''skipped'')');
  end loop;
end $patch$;
CREATE OR REPLACE FUNCTION public.booking_queue_info(p_reference text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare v_booking public.appointments%rowtype; v_current integer; v_ahead integer; v_minutes integer;
begin
    select * into v_booking from public.appointments where reference=p_reference and patient_profile_id=auth.uid();
    if v_booking.id is null then raise exception 'Booking not found'; end if;
    select queue_number into v_current from public.appointments where clinic_id=v_booking.clinic_id and appointment_date=v_booking.appointment_date and status='in_progress';
    select count(*) into v_ahead from public.appointments where clinic_id=v_booking.clinic_id and appointment_date=v_booking.appointment_date and queue_number<v_booking.queue_number and status in ('pending','confirmed','checked_in','in_progress');
    select average_visit_minutes into v_minutes from public.clinic_settings where clinic_id=v_booking.clinic_id;
    return jsonb_build_object('current',coalesce(v_current,0),'ahead',v_ahead,'waiting_minutes',v_ahead*coalesce(v_minutes,10));
end;
$function$
;
CREATE OR REPLACE FUNCTION public.change_booking_status(p_reference text, p_action text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare
    v_user uuid := auth.uid();
    v_clinic_id bigint;
    v_owner uuid;
    v_booking public.appointments%rowtype;
    v_today date := (now() at time zone 'Africa/Cairo')::date;
    v_next integer;
begin
    if v_user is null then raise exception 'Authentication required'; end if;
    select a.clinic_id into v_clinic_id from public.appointments a join public.clinics c on c.id=a.clinic_id
      where a.reference=p_reference and (a.patient_profile_id=v_user or c.owner_id=v_user);
    if v_clinic_id is null then raise exception 'Booking not found'; end if;
    select owner_id into v_owner from public.clinics where id=v_clinic_id for update;
    select * into v_booking from public.appointments where reference=p_reference and clinic_id=v_clinic_id for update;
    if v_owner <> v_user then
        if v_booking.patient_profile_id is distinct from v_user or p_action <> 'cancelled' or v_booking.status not in ('pending','confirmed') then raise exception 'Not permitted'; end if;
    elsif p_action = 'confirmed' and v_booking.status='pending' then null;
    elsif p_action = 'checked_in' and v_booking.status in ('pending','confirmed') and v_booking.appointment_date=v_today then null;
    elsif p_action = 'in_progress' and v_booking.status='checked_in' and v_booking.appointment_date=v_today then
        if exists(select 1 from public.appointments where clinic_id=v_clinic_id and status='in_progress') then raise exception 'Consultation in progress'; end if;
    elsif p_action = 'completed' and v_booking.status='in_progress' then null;
    elsif p_action = 'cancelled' and v_booking.status in ('pending','confirmed','checked_in') then null;
    elsif p_action = 'skipped' and v_booking.status in ('pending','confirmed','checked_in','in_progress') and v_booking.appointment_date=v_today then null;
    elsif p_action = 'postpone' and v_booking.status in ('pending','confirmed','checked_in') and v_booking.appointment_date=v_today then
        select coalesce(max(queue_number),0)+1 into v_next from public.appointments where clinic_id=v_clinic_id and appointment_date=v_today;
        update public.appointments set queue_number=v_next,status='checked_in' where id=v_booking.id;
        return;
    else raise exception 'Invalid status transition'; end if;
    update public.appointments set status=p_action,
        started_at=case when p_action='in_progress' then now() else started_at end,
        completed_at=case when p_action='completed' then now() else completed_at end
    where id=v_booking.id;
end;
$function$
;
drop function public.queue_block_duplicate(), public.queue_reset_on_move(), public.queue_check_in(text), public.queue_next(text),
  public.queue_call(text), public.queue_close_window(date,text), public.queue_clinic_state(), public.queue_start(bigint,text,boolean),
  public.queue_pick(bigint), public.queue_block(bigint), public.queue_owner_clinic(), public.queue_window(text), public.queue_now();
commit;
