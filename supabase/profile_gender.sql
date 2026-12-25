-- Add optional gender to user profiles.
-- Safe to re-run.

begin;

alter table public.profiles
    add column if not exists gender text;

do $$
begin
    if not exists (
        select 1
        from pg_constraint
        where conname = 'profiles_gender_allowed'
          and conrelid = 'public.profiles'::regclass
    ) then
        alter table public.profiles
            add constraint profiles_gender_allowed
            check (
                gender is null
                or gender in ('male', 'female', 'custom')
            );
    end if;
end;
$$;

commit;
