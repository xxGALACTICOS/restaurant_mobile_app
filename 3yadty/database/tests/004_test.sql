-- Fixed clock: 2030-01-07 14:00 Cairo.
create or replace function public.queue_now() returns timestamp language sql stable set search_path='' as $$ select timestamp '2030-01-07 14:00' $$;
insert into public.clinics values (1,'00000000-0000-0000-0000-000000000001',100);
insert into public.clinic_settings(clinic_id) values (1);
-- reset(numbers present, in progress number): fills visits 1..12 of one window.
create function public.t_reset(present int[], cur int, absent_skipped int[] default '{}', penalty int default 5) returns void language sql as $$
  delete from public.appointments;
  update public.clinic_settings set late_penalty_turns=penalty;
  insert into public.appointments(reference,clinic_id,clinic_patient_id,patient_name,appointment_date,period_id,queue_number,source,status,started_at,checked_in_at,skipped_at,skip_reason)
  select 'r'||n,1,null,'p'||n,'2030-01-07','13:00-17:00',n,'manual',
    case when n=cur then 'in_progress' when n=any(present) then 'checked_in' when n=any(absent_skipped) then 'skipped' else 'pending' end,
    case when n=cur then now() end, case when n=any(present) then now() end,
    case when n=any(absent_skipped) then now() end, case when n=any(absent_skipped) then 'absent' end
  from generate_series(1,12) n where n>=least(cur,3) and (n=cur or n=any(present) or n=any(absent_skipped) or n<=7);
$$;
create function public.t_order() returns text language sql as $$
  select string_agg(queue_number::text, ',' order by coalesce(queue_position,queue_number), checked_in_at)
  from public.appointments where status='checked_in' $$;
create function public.t_is(got text, want text, label text) returns void language plpgsql as $$
begin if got is distinct from want then raise exception '% : got %, want %', label, got, want; end if; raise notice 'PASS %', label; end $$;

set test.uid = '00000000-0000-0000-0000-000000000001';
do $$
declare j jsonb;
begin
  perform t_reset(array[7],3);
  j := queue_next('r3');
  perform t_is(j->>'next','r7','A1 absent 4-6 skipped, 7 enters');
  perform t_is((select count(*)::text from appointments where status='skipped' and skip_reason='absent'),'3','A1 three skipped');
  j := queue_next('r3');
  perform t_is(j->>'reason','stale','double finish is ignored');
  perform t_is((select status from appointments where reference='r7'),'in_progress','second visit still open');

  perform t_reset(array[6,7,8,9,10,11],5,array[4]);
  perform queue_check_in('r4');
  perform t_is(t_order(),'6,7,8,9,10,4,11','A2 penalty 5');
  perform queue_check_in('r4');
  perform t_is(t_order(),'6,7,8,9,10,4,11','A5 repeated check-in');
  perform t_is((select queue_number::text from appointments where reference='r4'),'4','A5 number unchanged');

  perform t_reset(array[6,7,8],5,array[4],0);
  perform queue_check_in('r4');
  perform t_is(t_order(),'4,6,7,8','A3 penalty 0');

  perform t_reset(array[6,7],5,array[4]);
  perform queue_check_in('r4');
  perform t_is(t_order(),'6,7,4','A4 fewer than penalty');

  perform t_reset(array[6,7,8,9,10,11],5,array[3,4]);
  perform queue_check_in('r4'); perform queue_check_in('r3');
  perform t_is(t_order(),'6,7,8,9,10,4,3,11','two late patients keep arrival order');

  perform t_reset(array[]::int[],3);
  j := queue_next('r3');
  perform t_is(j->>'reason','nobody_present','nobody present');
  perform t_is((select count(*)::text from appointments where status='skipped'),'0','nobody skipped while waiting');

  perform t_reset(array[6],3);
  update appointments set period_id='18:00-20:00' where reference='r6';
  j := queue_next('r3');
  perform t_is(j->>'reason','nobody_present','later window is not called');

  perform t_reset(array[6],3);
  perform change_booking_status('r6','postpone');
  perform t_is((select queue_number::text from appointments where reference='r6'),'6','postpone keeps number');
  begin
    perform change_booking_status('r4','in_progress'); raise exception 'absent patient started';
  exception when others then perform t_is(sqlerrm,'Invalid status transition','absent cannot start'); end;

  begin
    perform queue_close_window('2030-01-07','13:00-17:00'); raise exception 'closed early';
  exception when others then perform t_is(sqlerrm,'Window still open','open window not closed'); end;

  perform t_reset(array[7],3);
  update appointments set clinic_patient_id='00000000-0000-0000-0000-0000000000aa' where reference='r4';
  perform queue_next('r3');
  begin
    insert into appointments(clinic_id,clinic_patient_id,patient_name,appointment_date,period_id,queue_number,source)
      values(1,'00000000-0000-0000-0000-0000000000aa','dup','2030-01-07','13:00-17:00',99,'manual');
    raise exception 'duplicate accepted';
  exception when others then perform t_is(sqlerrm,'Existing booking','skipped patient cannot rebook'); end;

  update appointments set patient_profile_id='00000000-0000-0000-0000-000000000002' where reference='r4';
  perform set_config('test.uid','00000000-0000-0000-0000-000000000002',false);
  j := booking_queue_info('r4');
  perform t_is(j->>'status','skipped','patient sees skipped');
  begin
    perform queue_check_in('r4'); raise exception 'patient checked in';
  exception when others then perform t_is(sqlerrm,'Clinic required','patient cannot check in'); end;
  perform set_config('test.uid','00000000-0000-0000-0000-000000000001',false);
end $$;
