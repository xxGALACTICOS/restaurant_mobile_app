-- Disposable local PostgreSQL ONLY. Apply 007_stubs + 001..005 + 007 first.
create or replace function public.queue_now() returns timestamp language sql stable set search_path='' as
$$ select timestamp '2030-01-07 14:00' $$;
create or replace function public.t_is(got text, want text, label text) returns void language plpgsql as $$
begin if got is distinct from want then raise exception '% : got %, want %', label, got, want; end if; raise notice 'PASS %', label; end $$;

insert into public.profiles(id,role,full_name,phone) values
 ('00000000-0000-0000-0000-000000000001','clinic','دكتور أول','01000000003'),
 ('00000000-0000-0000-0000-000000000002','patient','مريض أول','01000000001'),
 ('00000000-0000-0000-0000-000000000003','patient','مريض ثاني','01000000002'),
 ('00000000-0000-0000-0000-000000000004','clinic','دكتور ثاني','01000000004');
insert into public.clinics(id,owner_id,name) values
 (1,'00000000-0000-0000-0000-000000000001','عيادة أولى'),
 (2,'00000000-0000-0000-0000-000000000004','عيادة ثانية');
insert into public.clinic_settings(clinic_id,daily_limit,average_visit_minutes) values (1,25,10),(2,25,10);
insert into public.working_hours(clinic_id,weekday,enabled,start_time,end_time)
  select 1, w, true, '09:00', '23:59' from generate_series(0,6) w;
insert into public.working_hours(clinic_id,weekday,enabled,start_time,end_time)
  select 2, w, true, '09:00', '23:59' from generate_series(0,6) w;

do $$
declare
  v_uid text := '00000000-0000-0000-0000-000000000002';
  v_owner1 text := '00000000-0000-0000-0000-000000000001';
  v_owner2 text := '00000000-0000-0000-0000-000000000004';
  v_uid2 text := '00000000-0000-0000-0000-000000000003';
  d1 date := (statement_timestamp() at time zone 'Africa/Cairo')::date + 1;
  d2 date := (statement_timestamp() at time zone 'Africa/Cairo')::date + 2;
  a jsonb;
  a2 public.appointments%rowtype;
  ref1 text;
  ref2 text;
begin
  -- A) Capacity release + rebooking + one patient-cancel notification to clinic.
  update public.clinic_settings set daily_limit=1 where clinic_id=1;
  perform set_config('test.uid', v_uid, true);
  begin
    perform public.book_quoted_window_v1(1,d1,'09:00-23:59','مريض أول','',99999);
    raise exception 'stale quote accepted';
  exception when others then perform t_is(sqlerrm,'Quote changed','stale quote'); end;
  begin
    perform public.book_quoted_window_v1(1,d1+6,'09:00-23:59','مريض أول','',100);
    raise exception 'day 8 accepted';
  exception when others then perform t_is(sqlerrm,'Window unavailable','day 8'); end;
  a2 := public.book_quoted_window_v1(1, d1, '09:00-23:59', 'مريض أول', '',100);
  perform t_is(a2.status,'pending','valid quote');
  ref1 := a2.reference;
  perform t_is(a2.queue_number::text, '1', 'A booking starts at 1');

  perform set_config('test.uid', v_uid2, true);
  begin
    perform public.book_patient_window_v2(1, d1, '09:00-23:59', 'مريض ثاني', '');
    raise exception 'full day accepted';
  exception when others then perform t_is(sqlerrm, 'Window unavailable', 'A full day rejected'); end;

  perform set_config('test.uid', v_uid, true);
  a := public.cancel_booking_v1(ref1, '  سبب سري للاختبار  ');
  perform t_is(a->>'status', 'cancelled', 'A patient cancels pending');
  perform t_is(a->>'cancelled_by_role', 'patient', 'A server actor role');
  perform t_is(a->>'cancelled_by', v_uid, 'A server actor id');
  perform t_is(a->>'cancellation_reason', 'سبب سري للاختبار', 'A reason trimmed');
  perform t_is(((a->>'cancelled_at') is not null)::text, 'true', 'A server cancellation time');
  perform t_is((select status from public.appointments where reference=ref1), 'cancelled', 'A row kept cancelled');
  perform t_is((select queue_number::text from public.appointments where reference=ref1), '1', 'A number unchanged');
  perform t_is((select reference from public.appointments where reference=ref1), ref1, 'A reference unchanged');
  perform t_is((select count(*)::text from public.account_notifications
    where recipient_id=v_owner1::uuid and kind='cancelled' and message like '%'||ref1||'%'), '1', 'A one clinic notification');
  perform t_is((select count(*)::text from public.account_notifications
    where recipient_id=v_uid::uuid and kind='cancelled' and message like '%'||ref1||'%'), '0', 'A patient not notified of own cancel');
  perform t_is((select count(*)::text from public.account_notifications
    where message like '%'||ref1||'%' and kind='baseline'), '0', 'A baseline trigger skipped for cancel');
  perform t_is((select count(*)::text from public.account_notifications
    where message like '%سبب سري للاختبار%' or title like '%سبب سري للاختبار%'), '0', 'A reason never in notifications');
  begin
    perform public.cancel_booking_v1(ref1, 'again');
    raise exception 'double cancel accepted';
  exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'A cancelled rejected'); end;
  perform t_is((select count(*)::text from public.account_notifications
    where recipient_id=v_owner1::uuid and kind='cancelled' and message like '%'||ref1||'%'), '1', 'A no duplicate notification');

  perform set_config('test.uid', v_uid2, true);
  a2 := public.book_patient_window_v2(1, d1, '09:00-23:59', 'مريض ثاني', '');
  ref2 := a2.reference;
  perform t_is(a2.queue_number::text, '2', 'A rebooking gets a new number, old number not reused');
  update public.clinic_settings set daily_limit=25 where clinic_id=1;

  -- B) Owner cancellation requires a real reason; manual without account notifies nobody.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status)
    values ('manual-no-account',2,null,'زائر يدوي','2030-02-01','09:00-12:00',1,'manual','pending');
  perform set_config('test.uid', v_owner2, true);
  begin
    perform public.cancel_booking_v1('manual-no-account', '   ');
    raise exception 'blank owner reason accepted';
  exception when others then perform t_is(sqlerrm, 'Cancellation reason required', 'B owner blank reason rejected'); end;
  begin
    perform public.cancel_booking_v1('manual-no-account', null);
    raise exception 'null owner reason accepted';
  exception when others then perform t_is(sqlerrm, 'Cancellation reason required', 'B owner null reason rejected'); end;
  perform t_is((select status from public.appointments where reference='manual-no-account'), 'pending', 'B rejected cancel unchanged');
  perform t_is((select count(*)::text from public.account_notifications where message like '%manual-no-account%'), '0', 'B no notification on rejected cancel');
  begin
    perform public.cancel_booking_v1('manual-no-account', repeat('س', 301));
    raise exception 'long reason accepted';
  exception when others then perform t_is(sqlerrm, 'Cancellation reason too long', 'B owner reason max 300'); end;
  a := public.cancel_booking_v1('manual-no-account', '  المريض طلب الإلغاء  ');
  perform t_is(a->>'status', 'cancelled', 'B owner cancels manual');
  perform t_is(a->>'cancellation_reason', 'المريض طلب الإلغاء', 'B owner reason stored');
  perform t_is((select count(*)::text from public.account_notifications where kind='cancelled' and message like '%manual-no-account%'), '0', 'B manual no account notifies nobody');

  -- Owner cancels linked patient booking: one notification to patient only.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status)
    values ('owner-cancel-linked',2,'00000000-0000-0000-0000-000000000002','مريض أول','2030-02-02','09:00-12:00',2,'manual','confirmed');
  perform public.cancel_booking_v1('owner-cancel-linked', 'إغلاق للصيانة');
  perform t_is((select count(*)::text from public.account_notifications
    where recipient_id=v_uid::uuid and kind='cancelled' and message like '%owner-cancel-linked%'), '1', 'B linked patient notified once');
  perform t_is((select count(*)::text from public.account_notifications
    where recipient_id=v_owner2::uuid and kind='cancelled' and message like '%owner-cancel-linked%'), '0', 'B clinic not notified of own cancel');
  perform t_is((select count(*)::text from public.account_notifications where message like '%إغلاق للصيانة%'), '0', 'B owner reason not in notifications');

  -- C) Eligibility matrix checked from actual attendance/time fields.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status,checked_in_at,started_at,skip_reason) values
   ('c-pending',1,'00000000-0000-0000-0000-000000000002','p','2030-03-01','09:00-10:00',1,'manual','pending',null,null,null),
   ('c-confirmed',1,'00000000-0000-0000-0000-000000000002','p','2030-03-02','09:00-10:00',1,'manual','confirmed',null,null,null),
   ('c-absent',1,'00000000-0000-0000-0000-000000000002','p','2030-03-03','09:00-10:00',1,'manual','skipped',null,null,'absent'),
   ('c-checked-owner',1,'00000000-0000-0000-0000-000000000002','p','2030-03-04','09:00-10:00',1,'manual','checked_in',now(),null,null),
   ('c-checked-patient',1,'00000000-0000-0000-0000-000000000002','p','2030-03-05','09:00-10:00',1,'manual','checked_in',now(),null,null),
   ('c-manual-after',1,'00000000-0000-0000-0000-000000000002','p','2030-03-06','09:00-10:00',1,'manual','skipped',now(),null,'manual'),
   ('c-manual-after-patient',1,'00000000-0000-0000-0000-000000000002','p','2030-03-07','09:00-10:00',1,'manual','skipped',now(),null,'manual'),
   ('c-manual-started',1,'00000000-0000-0000-0000-000000000002','p','2030-03-08','09:00-10:00',1,'manual','skipped',now(),now(),'manual'),
   ('c-ambiguous-absent',1,'00000000-0000-0000-0000-000000000002','p','2030-03-09','09:00-10:00',1,'manual','skipped',now(),null,'absent'),
   ('c-ambiguous-old',1,'00000000-0000-0000-0000-000000000002','p','2030-03-10','09:00-10:00',1,'manual','skipped',null,null,null),
   ('c-inprogress',1,'00000000-0000-0000-0000-000000000002','p','2030-03-11','09:00-10:00',1,'manual','in_progress',now(),now(),null),
   ('c-completed',1,'00000000-0000-0000-0000-000000000002','p','2030-03-12','09:00-10:00',1,'manual','completed',now(),now(),null),
   ('c-noshow',1,'00000000-0000-0000-0000-000000000002','p','2030-03-13','09:00-10:00',1,'manual','no_show',null,null,null),
   ('c-cancelled',1,'00000000-0000-0000-0000-000000000002','p','2030-03-14','09:00-10:00',1,'manual','pending',null,null,null);

  perform set_config('test.uid', v_uid, true);
  perform public.cancel_booking_v1('c-pending', null);
  perform t_is((select cancellation_reason from public.appointments where reference='c-pending'), null, 'C optional patient reason null');
  perform public.cancel_booking_v1('c-confirmed', 'ظرف');
  perform t_is((select status from public.appointments where reference='c-confirmed'), 'cancelled', 'C confirmed patient allowed');
  perform t_is((select cancellation_reason from public.appointments where reference='c-confirmed'), 'ظرف', 'C patient reason stored');
  perform public.cancel_booking_v1('c-absent', null);
  perform t_is((select status from public.appointments where reference='c-absent'), 'cancelled', 'C skipped absent patient allowed');
  perform public.cancel_booking_v1('c-cancelled', null);
  perform t_is((select status from public.appointments where reference='c-cancelled'), 'cancelled', 'C pending patient allowed');
  begin perform public.cancel_booking_v1('c-checked-patient', null); raise exception 'patient checked in'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C checked_in patient rejected'); end;
  begin perform public.cancel_booking_v1('c-manual-after-patient', null); raise exception 'patient manual skipped'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C manual skipped patient rejected'); end;
  begin perform public.cancel_booking_v1('c-ambiguous-absent', null); raise exception 'ambiguous patient'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C ambiguous skipped patient rejected'); end;
  begin perform public.cancel_booking_v1('c-ambiguous-old', null); raise exception 'old skipped patient'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C old skipped without proof patient rejected'); end;
  begin perform public.cancel_booking_v1('c-inprogress', null); raise exception 'patient in progress'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C in_progress patient rejected'); end;

  perform set_config('test.uid', v_owner1, true);
  perform public.cancel_booking_v1('c-checked-owner', 'المريض لم يعد يرغب');
  perform t_is((select status from public.appointments where reference='c-checked-owner'), 'cancelled', 'C checked_in owner allowed');
  perform t_is((select cancellation_reason from public.appointments where reference='c-checked-owner'), 'المريض لم يعد يرغب', 'C owner reason stored');
  perform public.cancel_booking_v1('c-manual-after', 'تأجيل بالعيادة');
  perform t_is((select status from public.appointments where reference='c-manual-after'), 'cancelled', 'C manual skipped owner allowed before start');
  begin perform public.cancel_booking_v1('c-manual-started', 'سبب'); raise exception 'owner manual started'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C skipped after started owner rejected'); end;
  begin perform public.cancel_booking_v1('c-ambiguous-absent', 'سبب'); raise exception 'owner ambiguous absent'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C ambiguous skipped owner rejected'); end;
  begin perform public.cancel_booking_v1('c-ambiguous-old', 'سبب'); raise exception 'owner ambiguous old'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C ambiguous old skipped owner rejected'); end;
  begin perform public.cancel_booking_v1('c-inprogress', 'سبب'); raise exception 'owner in progress'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C in_progress owner rejected'); end;
  begin perform public.cancel_booking_v1('c-completed', 'سبب'); raise exception 'owner completed'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C completed owner rejected'); end;
  begin perform public.cancel_booking_v1('c-noshow', 'سبب'); raise exception 'owner no_show'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C no_show owner rejected'); end;
  begin perform public.cancel_booking_v1('c-cancelled', 'سبب'); raise exception 'owner cancelled'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C cancelled owner rejected'); end;
  begin perform public.cancel_booking_v1('c-checked-owner', 'مرة ثانية'); raise exception 'owner double cancel'; exception when others then perform t_is(sqlerrm, 'Cancellation not permitted', 'C cancelled row remains rejected'); end;

  -- D) Ownership isolation.
  perform set_config('test.uid', v_owner2, true);
  begin perform public.cancel_booking_v1('c-inprogress', 'سبب'); raise exception 'other clinic owner'; exception when others then perform t_is(sqlerrm, 'Booking not found', 'D other clinic owner rejected'); end;
  perform set_config('test.uid', v_uid2, true);
  begin perform public.cancel_booking_v1('c-ambiguous-old', 'سبب'); raise exception 'other patient'; exception when others then perform t_is(sqlerrm, 'Booking not found', 'D other patient rejected'); end;

  -- E) Direct update/delete/trigger bypass and legacy RPC.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status)
    values ('e-direct',1,'00000000-0000-0000-0000-000000000002','p','2030-04-01','09:00-10:00',1,'manual','pending'),
           ('e-legacy-patient',1,'00000000-0000-0000-0000-000000000002','p','2030-04-02','09:00-10:00',1,'manual','pending'),
           ('e-legacy-owner',1,'00000000-0000-0000-0000-000000000002','p','2030-04-03','09:00-10:00',1,'manual','pending'),
           ('e-owner-confirm',1,'00000000-0000-0000-0000-000000000002','p','2030-04-04','09:00-10:00',1,'manual','pending');
  begin insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status)
    values ('e-direct-insert',1,'00000000-0000-0000-0000-000000000002','p','2030-04-05','09:00-10:00',1,'manual','cancelled');
    raise exception 'direct cancelled insert accepted';
  exception when others then perform t_is(sqlerrm, 'Use cancel_booking_v1', 'E direct cancelled insert blocked'); end;
  begin update public.appointments set status='cancelled' where reference='e-direct'; raise exception 'direct cancel accepted';
  exception when others then perform t_is(sqlerrm, 'Use cancel_booking_v1', 'E direct update blocked'); end;
  begin update public.appointments set cancellation_reason='x' where reference='e-direct'; raise exception 'direct reason accepted';
  exception when others then perform t_is(sqlerrm, 'Use cancel_booking_v1', 'E direct reason blocked'); end;
  update public.appointments set notes='legit clinic note' where reference='e-direct';
  perform t_is((select notes from public.appointments where reference='e-direct'), 'legit clinic note', 'E other updates preserved');

  perform set_config('test.uid', v_uid, true);
  perform public.change_booking_status('e-legacy-patient', 'cancelled');
  perform t_is((select status from public.appointments where reference='e-legacy-patient'), 'cancelled', 'E legacy patient cancel uses rules');
  perform t_is((select cancelled_by_role from public.appointments where reference='e-legacy-patient'), 'patient', 'E legacy sets server actor');
  begin delete from public.appointments where reference='e-legacy-patient'; raise exception 'cancelled delete accepted';
  exception when others then perform t_is(sqlerrm, 'Cancelled booking is final', 'E cancelled delete blocked'); end;
  perform t_is((select count(*)::text from public.appointments where reference='e-legacy-patient'), '1', 'E cancelled row kept after delete attempt');
  begin update public.appointments set queue_number=99 where reference='e-legacy-patient'; raise exception 'cancelled renumber accepted';
  exception when others then perform t_is(sqlerrm, 'Cancelled booking is final', 'E cancelled renumber blocked'); end;

  perform set_config('test.uid', v_owner1, true);
  begin perform public.change_booking_status('e-legacy-owner', 'cancelled'); raise exception 'legacy owner no reason';
  exception when others then perform t_is(sqlerrm, 'Cancellation reason required', 'E legacy owner cancel requires reason'); end;
  perform t_is((select status from public.appointments where reference='e-legacy-owner'), 'pending', 'E legacy owner unchanged');
  perform public.change_booking_status('e-owner-confirm', 'confirmed');
  perform t_is((select status from public.appointments where reference='e-owner-confirm'), 'confirmed', 'E other transitions preserved');
  begin update public.appointments set status='pending' where reference='e-legacy-patient'; raise exception 'undo cancel accepted';
  exception when others then perform t_is(sqlerrm, 'Cancelled booking is final', 'E cancelled row final'); end;

  -- F) Cancelling number 4 of 3..7 keeps later numbers, frees capacity, next booking is 8,
  --    and cancellation never auto-starts a consultation.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status)
    select 'num-'||q,1,null,'p',d2,'09:00-23:59',q,'manual','pending'
    from generate_series(3,7) q;
  update public.clinic_settings set daily_limit=5 where clinic_id=1;
  perform set_config('test.uid', v_uid2, true);
  begin perform public.book_patient_window_v2(1,d2,'09:00-23:59','مريض ثاني',''); raise exception 'limit 5 accepted';
  exception when others then perform t_is(sqlerrm, 'Window unavailable', 'F daily limit still enforced'); end;
  perform set_config('test.uid', v_owner1, true);
  perform public.cancel_booking_v1('num-4', 'إلغاء رقم 4');
  perform t_is((select queue_number::text from public.appointments where reference='num-5'), '5', 'F later number unchanged');
  perform t_is((select status from public.appointments where reference='num-5'), 'pending', 'F later status unchanged');
  perform t_is((select count(*)::text from public.appointments where clinic_id=1 and appointment_date=d2 and status='in_progress'), '0', 'F no auto start');
  perform t_is((select status from public.appointments where reference='c-inprogress'), 'in_progress', 'F unrelated current visit untouched');
  perform set_config('test.uid', v_uid, true);
  a := (select to_jsonb(s) from public.patient_booking_slots_v2(1) s where visit_date=d2 and window_id='09:00-23:59');
  perform t_is(a->>'next_number', '8', 'F next number is 8, cancelled number not reused');
  select * into a2 from public.book_patient_window_v2(1,d2,'09:00-23:59','مريض أول','');
  perform t_is(a2.queue_number::text, '8', 'F rebooking after cancel gets 8');
  perform t_is((select count(*)::text from public.appointments where clinic_id=1 and appointment_date=d2 and status<>'cancelled'), '5', 'F capacity used back to limit');
  update public.clinic_settings set daily_limit=25 where clinic_id=1;

  -- G) Checked-in waiting cancellation by owner does not start consultation or touch current.
  insert into public.appointments(reference,clinic_id,patient_profile_id,patient_name,appointment_date,period_id,queue_number,source,status,checked_in_at,started_at)
    values ('g-wait',1,null,'wait','2030-03-11','09:00-10:00',2,'manual','checked_in',now(),null);
  perform set_config('test.uid', v_owner1, true);
  perform public.cancel_booking_v1('g-wait', 'طلب المريض');
  perform t_is((select status from public.appointments where reference='g-wait'), 'cancelled', 'G waiting cancelled');
  perform t_is((select status from public.appointments where reference='c-inprogress'), 'in_progress', 'G current untouched');
  perform t_is((select count(*)::text from public.appointments where clinic_id=1 and status='in_progress'), '1', 'G still one current');
end $$;

-- H) Cancellation reason visibility through RLS: only booking owner and clinic owner.
set role authenticated;
select set_config('test.uid', '00000000-0000-0000-0000-000000000002', false);
do $$
declare v_uid constant uuid := '00000000-0000-0000-0000-000000000002';
begin
  perform public.t_is((select count(*)::text from public.appointments where reference='c-confirmed'), '1', 'H patient reads own cancelled row');
  perform public.t_is((select cancellation_reason from public.appointments where reference='c-confirmed'), 'ظرف', 'H patient reads own reason');
  perform public.t_is((select count(*)::text from public.appointments where reference='c-checked-owner'), '1', 'H patient reads own owner-cancelled row');
  perform public.t_is((select cancellation_reason from public.appointments where reference='c-checked-owner'), 'المريض لم يعد يرغب', 'H patient reads owner reason on own booking');
  perform public.t_is((select count(*)::text from public.appointments where reference='manual-no-account'), '0', 'H patient cannot see clinic other booking');
  perform public.t_is((select count(*)::text from public.appointments where patient_profile_id is distinct from v_uid), '0', 'H other patient bookings hidden from patient');
end $$;
select set_config('test.uid', '00000000-0000-0000-0000-000000000003', false);
do $$
begin
  perform public.t_is((select count(*)::text from public.appointments where reference='c-checked-owner'), '0', 'H other patient cannot read reason');
  perform public.t_is((select count(*)::text from public.appointments where reference='c-confirmed'), '0', 'H other patient cannot read first patient row');
end $$;
select set_config('test.uid', '00000000-0000-0000-0000-000000000004', false);
do $$
begin
  perform public.t_is((select count(*)::text from public.appointments where reference='c-inprogress'), '0', 'H other clinic owner cannot read clinic row');
  perform public.t_is((select count(*)::text from public.appointments where reference='manual-no-account'), '1', 'H clinic owner reads own manual row');
  perform public.t_is((select cancellation_reason from public.appointments where reference='manual-no-account'), 'المريض طلب الإلغاء', 'H clinic owner reads own reason');
end $$;
reset role;
