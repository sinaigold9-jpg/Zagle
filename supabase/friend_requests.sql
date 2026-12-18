-- Zajel: retire the legacy friend-request system.
-- Direct messaging no longer requires friendship.

begin;

drop view if exists public.friends cascade;

drop table if exists public.friend_requests cascade;

drop function if exists public.guard_friend_request_update() cascade;
drop function if exists public.prevent_blocked_friend_request() cascade;
drop function if exists public.cleanup_friendship_after_block() cascade;
drop function if exists public.remove_friend(uuid) cascade;

commit;
