-- Mazoteca: perfil de un comandante (qué tan seguido aparece cada carta en sus decks de torneo)
-- y lista de comandantes con datos. Se puede ejecutar más de una vez.

create or replace function public.commander_profile(p_commander text) returns jsonb
language plpgsql stable security definer set search_path = public, extensions as $$
declare cid integer; n integer;
begin
  select c.id into cid from cards c where c.key = p_commander;
  if cid is null then return jsonb_build_object('decks', 0, 'cards', '[]'::jsonb); end if;
  select count(*) into n from tournament_decks d where d.commander_ids @> array[cid];
  if n = 0 then return jsonb_build_object('decks', 0, 'cards', '[]'::jsonb); end if;
  return jsonb_build_object('decks', n, 'cards', coalesce((
    select jsonb_agg(jsonb_build_object('k', c.key, 'n', c.name, 'p', round(x.cnt::numeric / n, 3)) order by x.cnt desc, c.key)
    from (
      select u.id, count(*) cnt
      from tournament_decks d, unnest(d.card_ids) u(id)
      where d.commander_ids @> array[cid] and not (u.id = any (d.commander_ids))
      group by u.id order by count(*) desc limit 400
    ) x join cards c on c.id = x.id), '[]'::jsonb));
end $$;

create or replace function public.commander_list() returns table (name text, decks bigint)
language sql stable security definer set search_path = public, extensions as $$
  select c.name, count(*) from tournament_decks d, unnest(d.commander_ids) u(id) join cards c on c.id = u.id
  group by c.name order by count(*) desc, c.name limit 3000
$$;

revoke execute on function public.commander_profile(text), public.commander_list() from public;
grant execute on function public.commander_profile(text), public.commander_list() to anon, authenticated, service_role;
