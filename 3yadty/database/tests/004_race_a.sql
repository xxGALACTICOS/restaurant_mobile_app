set test.uid='00000000-0000-0000-0000-000000000001'; begin; select public.queue_next('r3'); select pg_sleep(4); commit;
