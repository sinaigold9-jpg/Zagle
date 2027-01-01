create or replace function public.get_public_profile_by_username(
    p_username text
)
returns table (
    display_name text,
    username text,
    bio text,
    avatar_url text
)
language sql
stable
security definer
set search_path = ''
as $$
    select
        coalesce(
            nullif(pg_catalog.btrim(p.display_name), ''),
            nullif(pg_catalog.btrim(
                pg_catalog.concat_ws(' ', p.first_name, p.last_name)
            ), ''),
            nullif(pg_catalog.btrim(p.username), '')
        ),
        p.username,
        p.bio,
        p.avatar_url
    from public.profiles p
    where pg_catalog.lower(p.username) =
          pg_catalog.lower(pg_catalog.btrim(p_username))
      and p.is_discoverable = true
    limit 1;
$$;

revoke all on function
    public.get_public_profile_by_username(text)
    from public;

grant execute on function
    public.get_public_profile_by_username(text)
    to anon, authenticated;

notify pgrst, 'reload schema';
