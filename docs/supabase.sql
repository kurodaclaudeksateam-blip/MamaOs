-- Buzón cifrado de MamaOS. Ejecutar en el SQL Editor de un proyecto Supabase (plan gratis sirve).
-- El servidor solo guarda cajas cifradas (AES-256-GCM); no puede leer ubicación, audio ni texto.

create table if not exists public.mamaos_mailbox (
  id         bigserial primary key,
  pair_id    text        not null check (char_length(pair_id) between 16 and 64),
  to_role    text        not null check (to_role in ('senior','control')),
  box        text        not null check (char_length(box) < 1500000),  -- ~1 min de audio
  created_at timestamptz not null default now()
);
create index if not exists mamaos_mailbox_pair_idx on public.mamaos_mailbox (pair_id, to_role, id);

alter table public.mamaos_mailbox enable row level security;

-- Cada dispositivo envía su pair_id en la cabecera "x-pair-id": solo ve y borra su propio buzón.
create or replace function public.mamaos_pair() returns text language sql stable set search_path = '' as $$
  select coalesce(current_setting('request.headers', true)::json->>'x-pair-id', '')
$$;

drop policy if exists mamaos_mailbox_insert on public.mamaos_mailbox;
drop policy if exists mamaos_mailbox_select on public.mamaos_mailbox;
drop policy if exists mamaos_mailbox_delete on public.mamaos_mailbox;
create policy mamaos_mailbox_insert on public.mamaos_mailbox for insert to anon with check (pair_id = public.mamaos_pair());
create policy mamaos_mailbox_select on public.mamaos_mailbox for select to anon using (pair_id = public.mamaos_pair());
create policy mamaos_mailbox_delete on public.mamaos_mailbox for delete to anon using (pair_id = public.mamaos_pair());

-- Limpieza opcional: borrar mensajes de más de 7 días (requiere extensión pg_cron).
-- select cron.schedule('mamaos-clean', '0 4 * * *', $$delete from public.mamaos_mailbox where created_at < now() - interval '7 days'$$);

-- Contador de descargas de la página (web/index.html)
create table if not exists public.mamaos_downloads (
  apk text primary key check (apk in ('full','test')),
  total bigint not null default 0,
  updated_at timestamptz not null default now()
);
insert into public.mamaos_downloads (apk) values ('full'),('test') on conflict do nothing;
alter table public.mamaos_downloads enable row level security;
create or replace function public.mamaos_download_hit(p_apk text)
returns bigint language plpgsql security definer set search_path = '' as $$
declare n bigint;
begin
  update public.mamaos_downloads set total = total + 1, updated_at = now() where apk = p_apk returning total into n;
  return n;
end $$;
create or replace function public.mamaos_download_counts()
returns table(apk text, total bigint) language sql stable security definer set search_path = '' as $$
  select d.apk, d.total from public.mamaos_downloads d
$$;
revoke all on function public.mamaos_download_hit(text) from public;
revoke all on function public.mamaos_download_counts() from public;
grant execute on function public.mamaos_download_hit(text) to anon, authenticated;
grant execute on function public.mamaos_download_counts() to anon, authenticated;

-- Versiones publicadas (Ajustes → Actualizaciones). Solo lectura pública.
create table if not exists public.mamaos_versions (
  id bigint generated always as identity primary key,
  flavor text not null check (flavor in ('pro','basic')),
  version_code int not null,
  version_name text not null,
  apk_path text not null,
  notes text not null default '',
  created_at timestamptz not null default now(),
  unique (flavor, version_code)
);
alter table public.mamaos_versions enable row level security;
create policy mamaos_versions_read on public.mamaos_versions for select to anon, authenticated using (true);
grant select on public.mamaos_versions to anon, authenticated;
