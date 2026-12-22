-- Reactions for direct and group chat messages.
create table if not exists public.message_reactions (
    id uuid primary key default gen_random_uuid(),
    message_id uuid not null references public.messages(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    emoji text not null,
    created_at timestamptz not null default now(),
    unique (message_id, user_id, emoji),
    constraint message_reactions_allowed_emoji
        check (emoji in ('😡', '😥', '♥️', '🤣', '👍'))
);

create index if not exists idx_message_reactions_message
    on public.message_reactions(message_id);

alter table public.message_reactions enable row level security;

drop policy if exists "message_reactions_select_member" on public.message_reactions;
create policy "message_reactions_select_member"
on public.message_reactions
for select using (
    exists (
        select 1
        from public.messages m
        join public.conversation_members cm
          on cm.conversation_id = m.conversation_id
        where m.id = message_reactions.message_id
          and cm.user_id = auth.uid()
    )
);

drop policy if exists "message_reactions_write_own" on public.message_reactions;
create policy "message_reactions_write_own"
on public.message_reactions
for all using (user_id = auth.uid())
with check (user_id = auth.uid());

grant select, insert, delete, update on public.message_reactions
    to authenticated;

-- Restrict channel reactions to the same five app reactions.
alter table public.channel_post_reactions
    drop constraint if exists channel_post_reactions_emoji_check;

alter table public.channel_post_reactions
    add constraint channel_post_reactions_allowed_emoji
    check (emoji in ('😡', '😥', '♥️', '🤣', '👍'));
