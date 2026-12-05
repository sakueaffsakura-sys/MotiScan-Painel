-- ===== Algoritmos: busca inteligente, recomendações, em alta, prioridades da equipe, obras duplicadas =====
create extension if not exists pg_trgm with schema extensions;
create extension if not exists unaccent with schema extensions;

-- texto normalizado: minúsculo e sem acento ("Vilã" = "vila")
create or replace function public.sem_acento(t text)
 returns text language sql immutable parallel safe set search_path to 'public', 'extensions'
as $$ select lower(extensions.unaccent('extensions.unaccent'::regdictionary, coalesce(t, ''))) $$;
create index if not exists obras_titulo_trgm on public.obras using gin (public.sem_acento(titulo) extensions.gin_trgm_ops);

-- 1) BUSCA: aceita sem acento, pedaço do nome, nome original, autor, gênero e erro de digitação.
--    Nota = melhor encaixe (igual > começa com > contém > parecido) + um empurrão de popularidade.
create or replace function public.buscar_obras(p_termo text, p_qtd integer default 30)
 returns setof public.obras language sql stable set search_path to 'public', 'extensions'
as $function$
  with t as (select public.sem_acento(btrim(p_termo)) as q),
  cats as (select c.id from public.categorias c, t where length(t.q) >= 3 and public.sem_acento(c.nome) like t.q || '%'),
  mx as (select greatest(max(ln(1 + visualizacoes)), 1) as m from public.obras where publicacao = 'publicado'),
  nota as (
    select o.id, greatest(
        case when public.sem_acento(o.titulo) = t.q then 1.0
             when public.sem_acento(o.titulo) like t.q || '%' then 0.92
             when public.sem_acento(o.titulo) like '% ' || t.q || '%' then 0.85
             when public.sem_acento(o.titulo) like '%' || t.q || '%' then 0.75
             when public.sem_acento(o.titulo_original) like '%' || t.q || '%' then 0.72
             when public.sem_acento(o.autor) like '%' || t.q || '%' or public.sem_acento(o.artista) like '%' || t.q || '%' then 0.62
             else 0 end,
        case when exists (select 1 from cats where cats.id = any(o.categoria_ids)) then 0.55 else 0 end,
        extensions.word_similarity(t.q, public.sem_acento(o.titulo)) * 0.8,
        extensions.similarity(t.q, public.sem_acento(o.titulo)) * 0.85,
        extensions.word_similarity(t.q, public.sem_acento(o.titulo_original)) * 0.6
      ) + 0.06 * ln(1 + o.visualizacoes) / mx.m as pontos
    from public.obras o, t, mx
    where o.publicacao = 'publicado'
      and (length(t.q) >= 2 or (length(t.q) = 1 and public.sem_acento(o.titulo) like t.q || '%'))
  )
  select o.* from public.obras o join nota n on n.id = o.id
  where n.pontos >= 0.36
  order by n.pontos desc, o.visualizacoes desc
  limit greatest(1, least(p_qtd, 60));
$function$;
grant execute on function public.buscar_obras(text, integer) to anon, authenticated;

-- 2) RECOMENDAÇÕES por perfil ("Feito para você")
--    gosto = categorias das obras salvas/lidas/bem avaliadas (categoria rara pesa mais que "Romance");
--    + quem tem as mesmas obras na lista também lê (filtragem colaborativa);
--    + popularidade e novidade para desempatar. Sem nada salvo: as mais populares e recentes.
create or replace function public.recomendar(p_perfil uuid default null, p_qtd integer default 12, p_publico text default null)
 returns json language plpgsql stable security definer set search_path to 'public'
as $function$
declare pid uuid;
begin
  if auth.uid() is null then return '[]'::json; end if;
  select id into pid from public.perfis_leitor
   where user_id = auth.uid() and id = coalesce(p_perfil, (select id from public.perfis_leitor where user_id = auth.uid() and principal));
  if pid is null then return '[]'::json; end if;
  return (
    with sementes as (
      select obra_id, sum(peso) as peso from (
        select obra_id, 3.0 as peso from public.favoritos where perfil_id = pid
        union all select obra_id, 2.0 + least(coalesce(array_length(lidos, 1), 0), 20) / 10.0 from public.leituras where perfil_id = pid
        union all select obra_id, case when valor > 0 then 2.5 else -4.0 end from public.avaliacoes where user_id = auth.uid()
      ) x group by obra_id
    ), freq as (
      select u.cat, count(*)::float8 as n from public.obras, unnest(categoria_ids) as u(cat) where publicacao = 'publicado' group by u.cat
    ), gosto as (
      select u.cat, sum(s.peso) / sqrt(f.n) as w
      from sementes s join public.obras o on o.id = s.obra_id cross join unnest(o.categoria_ids) as u(cat) join freq f on f.cat = u.cat
      where s.peso > 0 group by u.cat, f.n
    ), gnorm as (
      select cat, w / nullif(sqrt(sum(w * w) over ()), 0) as w from gosto
    ), lista_todos as (
      select perfil_id, obra_id from public.favoritos union select perfil_id, obra_id from public.leituras
    ), colegas as (
      select distinct x.perfil_id from lista_todos x join sementes s on s.obra_id = x.obra_id and s.peso > 0 where x.perfil_id <> pid
    ), coleitura as (
      select x.obra_id, count(distinct x.perfil_id)::float8 as n from lista_todos x join colegas k on k.perfil_id = x.perfil_id group by x.obra_id
    ), mx as (
      select greatest(max(ln(1 + visualizacoes)), 1) as mv, greatest((select max(n) from coleitura), 1) as mc from public.obras where publicacao = 'publicado'
    ), cand as (
      select o.id, o.categoria_ids,
        coalesce((select sum(g.w) from unnest(o.categoria_ids) as u(cat) join gnorm g on g.cat = u.cat) / sqrt(greatest(cardinality(o.categoria_ids), 1)), 0) as afin,
        coalesce(cl.n / mx.mc, 0) as col,
        ln(1 + o.visualizacoes) / mx.mv as pop,
        exp(-extract(epoch from (now() - coalesce(o.ultimo_cap_em, o.created_at))) / 86400.0 / 30.0) as novo
      from public.obras o cross join mx left join coleitura cl on cl.obra_id = o.id
      where o.publicacao = 'publicado'
        and not exists (select 1 from sementes s where s.obra_id = o.id)
        and (p_publico is null or o.publico = p_publico)
        and (coalesce(o.classificacao, '') <> '18'
             or exists (select 1 from sementes s join public.obras o2 on o2.id = s.obra_id where o2.classificacao = '18' and s.peso > 0))
    ), top as (
      select *, 0.50 * afin + 0.25 * col + 0.15 * pop + 0.10 * novo as nota from cand order by 0.50 * afin + 0.25 * col + 0.15 * pop + 0.10 * novo desc
      limit greatest(1, least(p_qtd, 40))
    )
    select coalesce(json_agg(json_build_object('id', t.id, 'motivo',
        case when t.col >= 0.34 then 'Quem lê o que você lê também lê'
             when t.afin > 0 then coalesce('Porque você leu ' || (
               select o2.titulo from sementes s join public.obras o2 on o2.id = s.obra_id where s.peso > 0
               order by cardinality(array(select unnest(o2.categoria_ids) intersect select unnest(t.categoria_ids))) desc, s.peso desc limit 1),
               'Combina com o que você gosta')
             else 'Popular na MotiScan' end) order by t.nota desc), '[]'::json)
    from top t);
end $function$;
revoke all on function public.recomendar(uuid, integer, text) from public, anon;
grant execute on function public.recomendar(uuid, integer, text) to authenticated;

-- 3) EM ALTA AGORA: atividade dos últimos 14 dias com peso que cai pela metade a cada ~2 dias
--    (leitura de verdade, obra salva, comentário, progresso) + capítulo novo + um pouco de popularidade.
create or replace function public.em_alta(p_qtd integer default 12, p_publico text default null)
 returns json language sql stable security definer set search_path to 'public'
as $function$
  with ev as (
    select obra_id, sum(w * exp(-extract(epoch from (now() - t)) / 86400.0 / 3.0)) as s from (
      select obra_id, 3.0 as w, atualizado_em as t from public.tempo_leitura where valida and atualizado_em > now() - interval '14 days'
      union all select obra_id, 1.5, atualizado_em from public.leituras where atualizado_em > now() - interval '14 days'
      union all select obra_id, 4.0, created_at from public.favoritos where created_at > now() - interval '14 days'
      union all select obra_id, 1.0, created_at from public.comentarios where created_at > now() - interval '14 days'
    ) x group by obra_id
  ), mx as (
    select greatest((select max(s) from ev), 1) as me, greatest(max(ln(1 + visualizacoes)), 1) as mv from public.obras where publicacao = 'publicado'
  )
  select coalesce(json_agg(id order by nota desc), '[]'::json) from (
    select o.id,
      0.60 * coalesce(ev.s, 0) / mx.me
      + 0.25 * exp(-extract(epoch from (now() - coalesce(o.ultimo_cap_em, o.created_at))) / 86400.0 / 4.0)
      + 0.15 * ln(1 + o.visualizacoes) / mx.mv as nota
    from public.obras o cross join mx left join ev on ev.obra_id = o.id
    where o.publicacao = 'publicado' and coalesce(o.classificacao, '') <> '18' and (p_publico is null or o.publico = p_publico)
    order by nota desc limit greatest(1, least(p_qtd, 40))
  ) t;
$function$;
grant execute on function public.em_alta(integer, text) to anon, authenticated;

-- 4) PRIORIDADES DA EQUIPE (painel): que obra atualizar primeiro.
--    Ritmo = mediana do intervalo entre os últimos capítulos (lotes importados juntos não contam);
--    atraso = dias sem capítulo - ritmo; quem espera = salvou com sino + já leu até o último capítulo.
create or replace function public.painel_prioridades(p_qtd integer default 8)
 returns json language plpgsql stable security definer set search_path to 'public'
as $function$
begin
  if not public.eh_admin() then raise exception 'Apenas administradores'; end if;
  return (
    with caps as (
      select obra_id, created_at, row_number() over (partition by obra_id order by created_at desc) as rn
      from public.capitulos where publicado
    ), difs as (
      select obra_id, extract(epoch from (created_at - lead(created_at) over (partition by obra_id order by created_at desc))) / 86400.0 as d, rn
      from caps where rn <= 12
    ), ritmo as (
      select obra_id, percentile_cont(0.5) within group (order by d) as mediana, count(*) as n from difs where d > 1.0 group by obra_id having count(*) >= 3
    ), espera as (
      select obra_id, count(distinct user_id) as n from (
        select f.obra_id, f.user_id from public.favoritos f where f.alertas
        union select l.obra_id, l.user_id from public.leituras l join public.obras o on o.id = l.obra_id where l.numero >= o.ultimo_cap_num
      ) x group by obra_id
    ), base as (
      select o.id, o.titulo, o.capa_url, o.ultimo_cap_num, o.ultimo_cap_em, o.visualizacoes, o.bettermanga_id is not null as automatica,
        least(greatest(coalesce(r.mediana, 7), 2), 30)::float8 as ritmo, coalesce(r.n, 0) as amostras, coalesce(e.n, 0) as esperando,
        extract(epoch from (now() - o.ultimo_cap_em)) / 86400.0 as dias_sem
      from public.obras o left join ritmo r on r.obra_id = o.id left join espera e on e.obra_id = o.id
      where o.publicacao = 'publicado' and o.status = 'em_andamento' and o.ultimo_cap_em is not null
    ), pont as (
      select *, greatest(dias_sem - ritmo, 0) as atraso,
        (1 + 2 * esperando + 0.3 * ln(1 + visualizacoes)) * (greatest(dias_sem - ritmo, 0) / greatest(ritmo, 1) + case when dias_sem > ritmo * 0.8 then 0.2 else 0 end) as nota
      from base
    )
    select coalesce(json_agg(json_build_object('id', id, 'titulo', titulo, 'capa_url', capa_url, 'ultimo_cap', ultimo_cap_num,
        'dias_sem', round(dias_sem::numeric, 1), 'ritmo', round(ritmo::numeric, 1), 'atraso', round(atraso::numeric, 1),
        'esperando', esperando, 'automatica', automatica, 'previsto', ultimo_cap_em + make_interval(secs => ritmo * 86400))
      order by nota desc), '[]'::json)
    from (select * from pont where nota > 0 order by nota desc limit greatest(1, least(p_qtd, 30))) t);
end $function$;
revoke all on function public.painel_prioridades(integer) from public, anon;
grant execute on function public.painel_prioridades(integer) to authenticated;

-- 5) OBRA DUPLICADA: ao cadastrar, avisa se já existe uma com nome parecido (título ou original)
create or replace function public.obras_parecidas(p_titulo text, p_ignorar bigint default null)
 returns json language sql stable security definer set search_path to 'public', 'extensions'
as $function$
  select case when not public.eh_equipe() or length(btrim(coalesce(p_titulo, ''))) < 3 then '[]'::json else coalesce((
    select json_agg(json_build_object('id', id, 'titulo', titulo, 'capa_url', capa_url, 'publicacao', publicacao, 'parecido', round((s * 100)::numeric)) order by s desc)
    from (select * from (
      select o.id, o.titulo, o.capa_url, o.publicacao, greatest(
        extensions.similarity(public.sem_acento(p_titulo), public.sem_acento(o.titulo)),
        extensions.similarity(public.sem_acento(p_titulo), public.sem_acento(o.titulo_original)),
        case when public.sem_acento(o.titulo) = public.sem_acento(p_titulo) then 1 else 0 end) as s
      from public.obras o where o.id is distinct from p_ignorar and o.publicacao <> 'lixeira'
    ) x0 where s >= 0.45 order by s desc limit 5) x), '[]'::json) end;
$function$;
revoke all on function public.obras_parecidas(text, bigint) from public, anon;
grant execute on function public.obras_parecidas(text, bigint) to authenticated;
