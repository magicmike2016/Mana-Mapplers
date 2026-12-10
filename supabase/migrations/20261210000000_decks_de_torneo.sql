-- Mazoteca: decks de torneo de TopDeck.gg e índice "carta -> comandantes".
-- Se puede ejecutar más de una vez sin perder datos.
-- No guarda nombres ni identificadores de jugadores.

create schema if not exists extensions;
create extension if not exists intarray with schema extensions;
create extension if not exists pg_net;
create extension if not exists pg_cron;

create table if not exists public.cards (
  id   integer generated always as identity primary key,
  key  text not null unique,   -- nombre normalizado, igual que en la app
  name text not null
);

create table if not exists public.tournament_decks (
  id            text primary key,          -- torneo + posición en la respuesta
  tid           text not null,
  event_name    text not null,
  event_date    date not null,
  format        text not null,
  players       integer not null,
  commander_key text not null,
  commander     text not null,
  commander_ids integer[] not null,
  card_ids      integer[] not null,        -- incluye comandantes, ordenado
  extra_qty     jsonb not null default '{}', -- solo cartas con más de una copia
  wins integer not null, losses integer not null, draws integer not null
);
create index if not exists tournament_decks_cards on public.tournament_decks using gin (card_ids extensions.gin__int_ops);
create index if not exists tournament_decks_commander on public.tournament_decks (commander_key);
create index if not exists tournament_decks_tid on public.tournament_decks (tid);
create index if not exists tournament_decks_date on public.tournament_decks (event_date);

create table if not exists public.sync_state (
  only_row   boolean primary key default true check (only_row),
  newest     timestamptz,
  oldest     timestamptz,
  started_at timestamptz,
  last_ok    timestamptz,
  last_error text
);
insert into public.sync_state default values on conflict do nothing;

-- Nadie lee ni escribe las tablas directamente: solo mediante las funciones de abajo.
alter table public.cards enable row level security;
alter table public.tournament_decks enable row level security;
alter table public.sync_state enable row level security;
revoke all on public.cards, public.tournament_decks, public.sync_state from anon, authenticated;

-- ---------- descarga (solo el servidor) ----------

-- Reparte el trabajo en tramos de 3 días y evita descargas simultáneas o repetidas.
create or replace function public.claim_sync() returns jsonb
language plpgsql security definer set search_path = '' as $$
declare s public.sync_state; f timestamptz; t timestamptz; k text;
begin
  select * into s from public.sync_state for update;
  if s.started_at > now() - interval '5 minutes' then return null; end if;
  if s.newest is null then
    k := 'new'; t := now(); f := t - interval '3 days';
  elsif s.newest < now() - interval '20 hours' then
    -- vuelve a leer los 2 días previos: algunas listas se publican tarde
    k := 'new'; f := s.newest - interval '2 days'; t := least(now(), s.newest + interval '3 days');
  elsif s.oldest > now() - interval '180 days' then
    k := 'old'; t := s.oldest; f := t - interval '3 days';
  else return null; end if;
  update public.sync_state set started_at = now() where only_row;
  return jsonb_build_object('kind', k, 'from', floor(extract(epoch from f))::bigint, 'to', floor(extract(epoch from t))::bigint);
end $$;

create or replace function public.finish_sync(p_kind text, p_from bigint, p_to bigint, p_error text default null) returns void
language plpgsql security definer set search_path = '' as $$
begin
  if p_error is not null then
    update public.sync_state set last_error = left(p_error, 300) where only_row;
    return;
  end if;
  update public.sync_state set last_ok = now(), last_error = null,
    newest = case when p_kind = 'new' then to_timestamp(p_to) else newest end,
    oldest = case when p_kind = 'old' then to_timestamp(p_from) else coalesce(oldest, to_timestamp(p_from)) end
  where only_row;
  delete from public.tournament_decks where event_date < current_date - 190;
end $$;

-- p: [{id,tid,event,date,format,players,commanders:[{k,n}],cards:[{k,n,q}],wins,losses,draws}]
create or replace function public.ingest_decks(p jsonb) returns integer
language plpgsql security definer set search_path = '' as $$
declare n integer;
begin
  insert into public.cards (key, name)
    select distinct on (c->>'k') c->>'k', c->>'n'
    from jsonb_array_elements(p) d, jsonb_array_elements((d->'commanders') || (d->'cards')) c
    order by c->>'k'
  on conflict (key) do nothing;
  delete from public.tournament_decks where tid in (select d->>'tid' from jsonb_array_elements(p) d);
  insert into public.tournament_decks
    select d->>'id', d->>'tid', d->>'event', (d->>'date')::date, d->>'format', (d->>'players')::int,
      (select string_agg(c->>'k', ' + ' order by c->>'k') from jsonb_array_elements(d->'commanders') c),
      (select string_agg(c->>'n', ' + ' order by c->>'k') from jsonb_array_elements(d->'commanders') c),
      (select array_agg(x.id order by x.id) from jsonb_array_elements(d->'commanders') c join public.cards x on x.key = c->>'k'),
      (select array_agg(distinct x.id order by x.id) from jsonb_array_elements((d->'commanders') || (d->'cards')) c join public.cards x on x.key = c->>'k'),
      coalesce((select jsonb_object_agg(x.id, (c->>'q')::int) from jsonb_array_elements(d->'cards') c join public.cards x on x.key = c->>'k' where (c->>'q')::int > 1), '{}'),
      (d->>'wins')::int, (d->>'losses')::int, (d->>'draws')::int
    from jsonb_array_elements(p) d;
  get diagnostics n = row_count;
  return n;
end $$;

-- ---------- consultas de la app ----------

-- Top de comandantes. Con p_card: los que usan esa carta. Sin p_card: los que más se parecen a tus cartas libres.
create or replace function public.top_commanders(p_free text[] default '{}', p_card text default null, p_format text default null, p_limit integer default 20)
returns table (commander text, decks bigint, decks_total bigint, win_rate numeric, free_avg numeric, cards_avg numeric, has_commander boolean, best_deck text, best_free integer)
language plpgsql stable security definer set search_path = public, extensions as $$
declare free integer[]; cid integer; lim integer := least(greatest(coalesce(p_limit, 20), 1), 50);
begin
  if cardinality(p_free) > 20000 then raise exception 'Demasiadas cartas'; end if;
  select coalesce(sort(array_agg(c.id)), '{}') into free from cards c where c.key = any (p_free);
  if p_card is not null then
    select c.id into cid from cards c where c.key = p_card;
    if cid is null then return; end if;
  elsif cardinality(free) = 0 then return; end if;
  return query
  with hit as (
    select d.*, icount(d.card_ids & free) as ov from tournament_decks d
    where (cid is null or (d.card_ids @> array[cid])) and (p_format is null or d.format = p_format)
  ), agg as (
    select h.commander_key ck, min(h.commander) cm, count(*) n,
      round(100.0 * sum(h.wins) / nullif(sum(h.wins + h.losses + h.draws), 0), 1) wr,
      round(avg(h.ov), 1) fa, round(avg(icount(h.card_ids)), 1) ca,
      bool_or(h.commander_ids <@ free) hc,
      (array_agg(h.id order by h.ov desc, h.wins desc, h.id))[1] bd, max(h.ov) bo
    from hit h group by h.commander_key
  )
  select a.cm, a.n, (select count(*) from tournament_decks t where t.commander_key = a.ck and (p_format is null or t.format = p_format)),
    a.wr, a.fa, a.ca, a.hc, a.bd, a.bo
  from agg a
  order by case when cid is null then a.bo end desc nulls last, a.n desc, a.cm
  limit lim;
end $$;

create or replace function public.get_deck(p_id text) returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', d.id, 'commander', d.commander, 'event', d.event_name, 'date', d.event_date, 'format', d.format,
    'players', d.players, 'wins', d.wins, 'losses', d.losses, 'draws', d.draws, 'url', 'https://topdeck.gg/event/' || d.tid,
    'cards', (select jsonb_agg(jsonb_build_object('n', c.name, 'q', coalesce((d.extra_qty->>c.id::text)::int, 1), 's', case when c.id = any (d.commander_ids) then 'C' else '' end) order by c.name)
              from public.cards c where c.id = any (d.card_ids)))
  from public.tournament_decks d where d.id = p_id
$$;

create or replace function public.data_status() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('decks', (select count(*) from public.tournament_decks), 'from', (select min(event_date) from public.tournament_decks),
    'to', (select max(event_date) from public.tournament_decks), 'updated', s.last_ok, 'error', s.last_error is not null) from public.sync_state s
$$;

revoke execute on function public.claim_sync(), public.finish_sync(text, bigint, bigint, text), public.ingest_decks(jsonb) from public, anon, authenticated;
grant execute on function public.claim_sync(), public.finish_sync(text, bigint, bigint, text), public.ingest_decks(jsonb) to service_role;
revoke execute on function public.top_commanders(text[], text, text, integer), public.get_deck(text), public.data_status() from public;
grant execute on function public.top_commanders(text[], text, text, integer), public.get_deck(text), public.data_status() to anon, authenticated, service_role;

-- ---------- horario ----------
-- Llama a la función cada 10 minutos. claim_sync decide si hay algo que hacer.
select cron.schedule('mazoteca-topdeck', '*/10 * * * *', $$
  select net.http_post(url := 'https://piffxdjmhhhxnmwxdole.supabase.co/functions/v1/sync-topdeck', timeout_milliseconds := 60000)
$$);
