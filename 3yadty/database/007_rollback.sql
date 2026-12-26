-- Safe rollback for 007. Keeps appointments, cancellation audit columns and cancellation
-- rows. Do NOT run unless Staging app/assistant are rolled back to the pre-007 contract.
begin;
drop function if exists public.book_quoted_window_v1(bigint,date,text,text,text,numeric);
do $windows$
begin
  execute replace(pg_get_functiondef('public.booking_windows_v3(bigint,uuid)'::regprocedure),
  '/* active_absence */ (a.patient_profile_id=auth.uid() and a.status=''skipped'' and a.skip_reason is not null) or ', '');
end $windows$;

drop trigger if exists appointments_guard_cancellation on public.appointments;
drop trigger if exists appointments_cancel_notification on public.appointments;
drop function if exists public.appointments_guard_cancellation();
drop function if exists public.notify_booking_cancellation();
drop function if exists public.cancel_booking_v1(text,text);
drop policy if exists appointments_cancel_private_read on public.appointments;

-- Restore the baseline notification trigger events (pre-007 behavior).
drop trigger if exists booking_notification on public.appointments;
drop trigger if exists booking_notification_insert on public.appointments;
create trigger booking_notification
  after insert or update of status, queue_number on public.appointments
  for each row execute function public.notify_booking_change();

-- Restore the pre-007 change_booking_status behavior (from 004/005).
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

revoke all on function public.change_booking_status(text,text) from public, anon, authenticated;
grant execute on function public.change_booking_status(text,text) to authenticated;
commit;

select true as rolled_back_with_records_kept,
  to_regprocedure('public.cancel_booking_v1(text,text)') is null as cancel_rpc_removed,
  exists(select from pg_trigger where tgrelid='public.appointments'::regclass
    and tgname='booking_notification' and tgenabled='O' and not tgisinternal) as baseline_notification_restored,
  not exists(select from pg_trigger where tgrelid='public.appointments'::regclass
    and tgname in ('appointments_guard_cancellation','appointments_cancel_notification') and not tgisinternal)
    as cancellation_triggers_removed;
