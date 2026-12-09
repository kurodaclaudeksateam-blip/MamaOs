-- Buzón cifrado de MamaOS. Ejecutar en el SQL Editor de un proyecto Supabase (plan gratis sirve).
-- El servidor solo guarda cajas cifradas (AES-256-GCM); no puede leer ubicación, audio ni texto.

create table if not exists public.mailbox (
  id         bigserial primary key,
  pair_id    text        not null check (char_length(pair_id) between 16 and 64),
  to_role    text        not null check (to_role in ('senior','control')),
  box        text        not null check (char_length(box) < 1500000),  -- ~1 min de audio
  created_at timestamptz not null default now()
);
create index if not exists mailbox_pair_idx on public.mailbox (pair_id, to_role, id);

alter table public.mailbox enable row level security;

-- Cada dispositivo envía su pair_id en la cabecera "x-pair-id": solo ve y borra su propio buzón.
create or replace function public.mamaos_pair() returns text language sql stable as $$
  select coalesce(current_setting('request.headers', true)::json->>'x-pair-id', '')
$$;

drop policy if exists mailbox_insert on public.mailbox;
drop policy if exists mailbox_select on public.mailbox;
drop policy if exists mailbox_delete on public.mailbox;
create policy mailbox_insert on public.mailbox for insert to anon with check (pair_id = public.mamaos_pair());
create policy mailbox_select on public.mailbox for select to anon using (pair_id = public.mamaos_pair());
create policy mailbox_delete on public.mailbox for delete to anon using (pair_id = public.mamaos_pair());

-- Limpieza opcional: borrar mensajes de más de 7 días (requiere extensión pg_cron).
-- select cron.schedule('mamaos-clean', '0 4 * * *', $$delete from public.mailbox where created_at < now() - interval '7 days'$$);
