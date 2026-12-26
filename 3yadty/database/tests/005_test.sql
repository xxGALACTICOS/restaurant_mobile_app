-- Disposable database ONLY, after 004_stubs, migrations through 005 and 004_test.
set test.uid='00000000-0000-0000-0000-000000000001';
do $$
declare j jsonb;
begin
  perform t_reset(array[6,7,8,9,10,11],5,array[3,4]);
  perform queue_check_in('r4');
  update clinic_settings set late_penalty_turns=0;
  perform queue_check_in('r3');
  perform t_is(t_order(),'3,6,7,8,9,10,4,11','new penalty only affects new arrivals');
  perform change_booking_status('r6','cancelled');
  perform t_is(t_order(),'3,7,8,9,10,4,11','cancel advances later visitors');
  update clinic_settings set is_open=false;
  perform t_is(queue_next('r5')->>'reason','closed','closed clinic');
  update clinic_settings set is_open=true;
  insert into working_hours(clinic_id,weekday,enabled,start_time,end_time,pause_start,pause_end)
      values(1,2,true,'09:00','20:00','13:30','14:30');
  perform t_is(queue_next()->>'reason','break','pause');
  delete from working_hours;
  perform t_reset(array[4,5],3);
  update appointments set period_id='09:00-12:00' where reference in ('r4','r6');
  perform t_is(queue_next('r3')->>'reason','review','doctor chooses previous window');
  perform t_is(queue_close_window('2030-01-07','09:00-12:00')::text,'1','absent only');
  perform t_is(queue_close_window('2030-01-07','09:00-12:00')::text,'0','close idempotent');
  perform t_is((select status from appointments where reference='r4'),'checked_in','leftover kept');
  perform t_is((select value->>'eligible' from jsonb_array_elements(queue_clinic_state()) where value->>'reference'='r5'),'true','current candidate');
  perform queue_call('r4');
  perform t_is(queue_next('r4')->>'next','r5','resume new period');
  perform t_reset(array[4,5,6],3);
  update appointments set patient_profile_id='00000000-0000-0000-0000-000000000002' where reference='r6';
  perform set_config('test.uid','00000000-0000-0000-0000-000000000002',false);
  j:=booking_queue_info('r6');
  perform t_is(j->>'ahead','2','current excluded');
  perform t_is(j->>'waiting_minutes','30','current counted once');
  perform t_is(queue_clinic_state()::text,'[]','other accounts see no names');
  perform set_config('test.uid','00000000-0000-0000-0000-000000000001',false);
end $$;
