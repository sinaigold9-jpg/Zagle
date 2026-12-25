create table if not exists public.signup_email_otp_attempts (
    id uuid primary key default gen_random_uuid(),
    email_normalized text not null,
    created_at timestamptz not null default now()
);

create index if not exists
    signup_email_otp_attempts_email_created_idx
on public.signup_email_otp_attempts (
    email_normalized,
    created_at
);

alter table public.signup_email_otp_attempts
    enable row level security;

revoke all on table public.signup_email_otp_attempts
    from public, anon, authenticated;

grant select, insert, delete
    on table public.signup_email_otp_attempts
    to service_role;


create or replace function public.reserve_signup_email_otp(
    p_email text
)
returns jsonb
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_email text;
    v_count integer;
    v_oldest timestamptz;
    v_reservation uuid;
    v_retry integer;
begin
    v_email := lower(trim(coalesce(p_email, '')));

    if v_email = ''
       or length(v_email) > 254
       or v_email !~ '^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$'
    then
        raise exception 'invalid_email';
    end if;

    -- تسلسل الطلبات المتزامنة للبريد نفسه.
    perform pg_advisory_xact_lock(hashtext(v_email));

    select count(*), min(created_at)
      into v_count, v_oldest
      from public.signup_email_otp_attempts
     where email_normalized = v_email
       and created_at > now() - interval '1 hour';

    if v_count >= 3 then
        v_retry := greatest(
            1,
            ceil(
                extract(
                    epoch from (
                        v_oldest + interval '1 hour' - now()
                    )
                )
            )::integer
        );

        return jsonb_build_object(
            'allowed', false,
            'retry_after_seconds', v_retry,
            'limit', 3
        );
    end if;

    insert into public.signup_email_otp_attempts (
        email_normalized
    )
    values (v_email)
    returning id into v_reservation;

    return jsonb_build_object(
        'allowed', true,
        'reservation_id', v_reservation,
        'remaining', 2 - v_count
    );
end;
$$;


create or replace function public.release_signup_email_otp(
    p_reservation_id uuid
)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
    delete from public.signup_email_otp_attempts
     where id = p_reservation_id;
end;
$$;


revoke all on function
    public.reserve_signup_email_otp(text)
    from public, anon, authenticated;

revoke all on function
    public.release_signup_email_otp(uuid)
    from public, anon, authenticated;

grant execute on function
    public.reserve_signup_email_otp(text)
    to service_role;

grant execute on function
    public.release_signup_email_otp(uuid)
    to service_role;
    
