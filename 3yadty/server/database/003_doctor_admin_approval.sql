alter table public."Doctors"
  add column if not exists "ApprovalStatus" text not null default 'Pending',
  add column if not exists "RejectionReason" text;
alter table public."Doctors" alter column "IsActive" set default false;
do $$
begin
  if not exists (select 1 from pg_constraint where conname = 'CK_Doctors_ApprovalStatus' and conrelid = 'public."Doctors"'::regclass) then
    alter table public."Doctors" add constraint "CK_Doctors_ApprovalStatus"
      check ("ApprovalStatus" in ('Pending', 'Approved', 'Rejected'));
  end if;
end $$;
update public."Doctors" set "IsActive" = false, "ApprovalStatus" = 'Pending' where "ApprovalStatus" = 'Pending';
