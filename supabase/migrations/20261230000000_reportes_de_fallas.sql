-- Mazoteca: reportes de fallas anónimos. Se puede ejecutar más de una vez.
-- La app solo puede agregar reportes con report_crash; nadie puede leerlos desde la app.
-- Para verlos: Supabase → Table Editor → app_crashes, o
--   select times, version, device, screen, trace, last_at from app_crashes order by last_at desc;

create table if not exists public.app_crashes (
  hash text primary key,
  times integer not null default 1,
  version text not null,
  device text not null,
  screen text not null,
  trace text not null,
  first_at timestamptz not null default now(),
  last_at timestamptz not null default now()
);
alter table public.app_crashes enable row level security;
revoke all on public.app_crashes from public, anon, authenticated;

-- La misma falla se cuenta en un solo renglón. Guarda hasta 1,000 fallas distintas y borra las que tienen más de 6 meses sin repetirse.
create or replace function public.report_crash(p_version text, p_device text, p_screen text, p_trace text) returns void
language plpgsql security definer set search_path = public as $$
declare h text; t text := left(coalesce(p_trace, ''), 5000);
begin
  if length(t) < 10 then return; end if;
  h := md5(left(coalesce(p_version, ''), 20) || t);
  update app_crashes set times = times + 1, last_at = now(), device = left(coalesce(p_device, ''), 80) where hash = h;
  if found then return; end if;
  delete from app_crashes where last_at < now() - interval '6 months';
  if (select count(*) from app_crashes) >= 1000 then return; end if;
  insert into app_crashes (hash, version, device, screen, trace)
  values (h, left(coalesce(p_version, ''), 20), left(coalesce(p_device, ''), 80), left(coalesce(p_screen, ''), 40), t)
  on conflict (hash) do update set times = app_crashes.times + 1, last_at = now();
end $$;

revoke execute on function public.report_crash(text, text, text, text) from public;
grant execute on function public.report_crash(text, text, text, text) to anon, authenticated, service_role;
