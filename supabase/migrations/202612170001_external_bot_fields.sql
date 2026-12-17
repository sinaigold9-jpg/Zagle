-- Zagle: External bot integration foundation
-- Additive migration: preserves existing bots and Zagl.bot commands.

begin;

alter table public.bots
    add column if not exists image_url text,
    add column if not exists integration_endpoint text,
    add column if not exists integration_enabled boolean
        not null default false;

-- Keep optional URLs within reasonable limits.
alter table public.bots
    drop constraint if exists bots_image_url_length_check;

alter table public.bots
    add constraint bots_image_url_length_check
    check (
        image_url is null
        or length(image_url) <= 2048
    );

alter table public.bots
    drop constraint if exists bots_integration_endpoint_length_check;

alter table public.bots
    add constraint bots_integration_endpoint_length_check
    check (
        integration_endpoint is null
        or length(integration_endpoint) <= 2048
    );

commit;
