-- Persistent AI Agent Conversations & Messages schema for 3yadty (Supabase).
-- Paste and run this script in the Supabase SQL Editor to store all patient &
-- doctor AI conversations directly in Supabase Postgres.

create table if not exists public.agent_conversations (
    id uuid primary key default gen_random_uuid(),
    user_id text not null,
    role text not null check (role in ('patient', 'clinic', 'nurse', 'doctor')),
    clinic_id bigint references public.clinics(id) on delete set null,
    title text not null default '',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.agent_messages (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.agent_conversations(id) on delete cascade,
    user_id text not null,
    sender text not null check (sender in ('user', 'assistant')),
    content text not null,
    tool_calls jsonb not null default '[]'::jsonb,
    created_at timestamptz not null default now()
);

create index if not exists idx_agent_conversations_user_updated
    on public.agent_conversations (user_id, updated_at desc);

create index if not exists idx_agent_messages_conversation_created
    on public.agent_messages (conversation_id, created_at asc);

alter table public.agent_conversations enable row level security;
alter table public.agent_messages enable row level security;

drop policy if exists "agent_conversations_own_all" on public.agent_conversations;
create policy "agent_conversations_own_all" on public.agent_conversations
    for all to authenticated
    using (user_id = auth.uid()::text)
    with check (user_id = auth.uid()::text);

drop policy if exists "agent_messages_own_all" on public.agent_messages;
create policy "agent_messages_own_all" on public.agent_messages
    for all to authenticated
    using (user_id = auth.uid()::text)
    with check (user_id = auth.uid()::text);
