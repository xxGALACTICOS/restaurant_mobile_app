create table if not exists public."PushDevices" (
  "Id" uuid primary key default gen_random_uuid(),
  "CreatedAt" timestamptz not null default now(),
  "UpdatedAt" timestamptz,
  "AuthUserId" text not null,
  "Token" text not null unique,
  "Platform" varchar(10) not null check ("Platform" in ('Android','iOS')),
  "DeviceId" varchar(200),
  "IsActive" boolean not null default true,
  "LastSeenAt" timestamptz not null default now()
);
create index if not exists "IX_PushDevices_User_Active"
  on public."PushDevices" ("AuthUserId","IsActive");
alter table public."PushDevices" enable row level security;
drop policy if exists "push_devices_owner_read" on public."PushDevices";
create policy "push_devices_owner_read" on public."PushDevices"
  for select to authenticated using ("AuthUserId"=(select auth.uid())::text);
drop policy if exists "push_devices_owner_insert" on public."PushDevices";
create policy "push_devices_owner_insert" on public."PushDevices"
  for insert to authenticated with check ("AuthUserId"=(select auth.uid())::text);
drop policy if exists "push_devices_owner_update" on public."PushDevices";
create policy "push_devices_owner_update" on public."PushDevices"
  for update to authenticated using ("AuthUserId"=(select auth.uid())::text)
  with check ("AuthUserId"=(select auth.uid())::text);
