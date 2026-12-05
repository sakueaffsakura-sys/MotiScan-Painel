-- ============================================================
-- Gemas por leitura: marca o tempo de cada leitor em cada capítulo
-- e, a cada 3–4 capítulos lidos DE VERDADE, dá 3 gemas.
-- ============================================================

-- tempo de leitura por leitor e capítulo (uma linha por par)
create table if not exists public.tempo_leitura (
  user_id uuid not null references auth.users(id) on delete cascade,
  capitulo_id bigint not null references public.capitulos(id) on delete cascade,
  obra_id bigint not null references public.obras(id) on delete cascade,
  segundos int not null default 0,          -- tempo ativo somado (o app só conta enquanto a pessoa rola/olha)
  paginas int not null default 0,           -- páginas do capítulo
  paginas_vistas int not null default 0,    -- até onde chegou
  valida boolean not null default false,    -- leitura que conta para o prêmio
  motivo text,                              -- por que não valeu (para o painel)
  criado_em timestamptz not null default now(),
  atualizado_em timestamptz not null default now(),
  primary key (user_id, capitulo_id)
);
create index if not exists tempo_leitura_obra_idx on public.tempo_leitura (obra_id);
create index if not exists tempo_leitura_valida_idx on public.tempo_leitura (user_id, valida, atualizado_em desc);
create index if not exists tempo_leitura_data_idx on public.tempo_leitura (atualizado_em);
alter table public.tempo_leitura enable row level security;
drop policy if exists ler on public.tempo_leitura;
create policy ler on public.tempo_leitura for select to authenticated
  using (user_id = (select auth.uid()) or (select public.eh_admin()));
-- ninguém grava direto: só pela função registrar_leitura()

-- contador de capítulos válidos e a meta atual (3 ou 4) na carteira
alter table public.carteiras add column if not exists leitura_seq int not null default 0;
alter table public.carteiras add column if not exists leitura_meta int not null default 3;

-- configurações (o painel muda)
insert into public.configuracoes (chave, valor) values
  ('leitura_gemas_ativo', 'true'),
  ('leitura_gemas_qtd', '3'),          -- gemas por prêmio
  ('leitura_caps_min', '3'),           -- prêmio a cada N capítulos: sorteia entre min e max
  ('leitura_caps_max', '4'),
  ('leitura_limite_dia', '30'),        -- máximo de gemas por leitura num dia
  ('leitura_seg_pagina', '1.5')        -- tempo mínimo por página (segundos)
on conflict (chave) do nothing;

create or replace function public.cfg_num(p_chave text, p_padrao numeric) returns numeric
language sql stable security definer set search_path = public as $$
  select coalesce((select nullif(trim(valor), '')::numeric from configuracoes where chave = p_chave), p_padrao);
$$;

-- O app chama ao terminar o capítulo e ao sair dele.
-- Regras para a leitura VALER (o "inteligente"):
--  1) capítulo publicado, de obra publicada, e a pessoa pode ler (pago = desbloqueado)
--  2) chegou ao fim (viu pelo menos 85% das páginas)
--  3) tempo ativo mínimo: páginas × N segundos (entre 20 s e 4 min) — ninguém lê 60 páginas em 10 s
--  4) cada capítulo vale uma vez só por pessoa (reler não conta de novo)
--  5) no máximo 1 leitura válida a cada 20 s (pular capítulos em sequência não conta)
--  6) limite de gemas por dia
create or replace function public.registrar_leitura(p_cap bigint, p_segundos int, p_paginas_vistas int, p_terminou boolean default false)
returns json language plpgsql security definer set search_path = public as $$
declare uid uuid := auth.uid(); c record; t record; cart record;
        seg int := least(greatest(coalesce(p_segundos, 0), 0), 3600);      -- no máximo 1h por envio
        minimo int; valeu boolean := false; v_motivo text; ganhou int := 0;
        v_qtd int := cfg_num('leitura_gemas_qtd', 3)::int;
        meta_min int := greatest(1, cfg_num('leitura_caps_min', 3)::int);
        meta_max int := greatest(meta_min, cfg_num('leitura_caps_max', 4)::int);
        limite int := cfg_num('leitura_limite_dia', 30)::int;
        hoje int;
begin
  if uid is null then return json_build_object('ok', false, 'motivo', 'sem login'); end if;
  if exists (select 1 from perfis where id = uid and banido) then return json_build_object('ok', false, 'motivo', 'conta banida'); end if;

  select cp.id, cp.obra_id, cp.preco, cp.publicado,
         coalesce(array_length(coalesce(pg.paginas, cp.paginas), 1), 0) as n, o.publicacao
    into c from capitulos cp join obras o on o.id = cp.obra_id left join capitulos_pagos pg on pg.capitulo_id = cp.id
   where cp.id = p_cap;
  if c.id is null or not c.publicado or c.publicacao <> 'publicado' then return json_build_object('ok', false, 'motivo', 'capítulo indisponível'); end if;
  if c.preco > 0 and not exists (select 1 from desbloqueios where user_id = uid and capitulo_id = p_cap) and not public.eh_equipe() then
    return json_build_object('ok', false, 'motivo', 'capítulo bloqueado');
  end if;

  -- soma o tempo (vários envios do mesmo capítulo vão acumulando)
  insert into tempo_leitura (user_id, capitulo_id, obra_id, segundos, paginas, paginas_vistas)
  values (uid, p_cap, c.obra_id, seg, c.n, least(greatest(coalesce(p_paginas_vistas, 0), 0), c.n))
  on conflict (user_id, capitulo_id) do update set
    segundos = least(tempo_leitura.segundos + excluded.segundos, 36000),
    paginas = excluded.paginas,
    paginas_vistas = greatest(tempo_leitura.paginas_vistas, excluded.paginas_vistas),
    atualizado_em = now()
  returning * into t;

  insert into carteiras (user_id) values (uid) on conflict do nothing;
  select * into cart from carteiras where user_id = uid for update;

  if coalesce((select valor from configuracoes where chave = 'leitura_gemas_ativo'), 'true') <> 'true' then
    return json_build_object('ok', true, 'valida', t.valida, 'ativo', false);
  end if;

  if not t.valida and coalesce(p_terminou, false) then
    minimo := least(240, greatest(20, ceil(c.n * cfg_num('leitura_seg_pagina', 1.5))::int));
    if c.n > 0 and t.paginas_vistas < ceil(c.n * 0.85) then v_motivo := 'não chegou ao fim';
    elsif t.segundos < minimo then v_motivo := format('rápido demais (%ss de %ss)', t.segundos, minimo);
    elsif exists (select 1 from tempo_leitura x where x.user_id = uid and x.valida and x.capitulo_id <> p_cap and x.atualizado_em > now() - interval '20 seconds') then
      v_motivo := 'capítulos seguidos rápido demais';
    else valeu := true; v_motivo := null;
    end if;
    update tempo_leitura set valida = valeu, motivo = v_motivo where user_id = uid and capitulo_id = p_cap;

    if valeu then
      cart.leitura_seq := cart.leitura_seq + 1;
      if cart.leitura_seq >= cart.leitura_meta then
        -- prêmio! (respeitando o limite do dia)
        select coalesce(sum(tg.qtd), 0) into hoje from transacoes_gemas tg
         where tg.user_id = uid and tg.motivo like 'Leitura:%' and tg.created_at > date_trunc('day', now() at time zone 'America/Sao_Paulo') at time zone 'America/Sao_Paulo';
        if hoje + v_qtd <= limite then
          ganhou := v_qtd;
          update carteiras set gemas = gemas + v_qtd, atualizado_em = now() where user_id = uid;
          insert into transacoes_gemas (user_id, qtd, motivo) values (uid, v_qtd, format('Leitura: %s capítulos lidos', cart.leitura_meta));
        end if;
        cart.leitura_seq := 0;
        cart.leitura_meta := meta_min + floor(random() * (meta_max - meta_min + 1))::int;   -- próxima meta: 3 ou 4
      end if;
      update carteiras set leitura_seq = cart.leitura_seq, leitura_meta = cart.leitura_meta where user_id = uid;
    end if;
  end if;

  return json_build_object(
    'ok', true, 'valida', valeu or t.valida, 'motivo', v_motivo, 'ganhou', ganhou,
    'faltam', greatest(cart.leitura_meta - cart.leitura_seq, 0), 'meta', cart.leitura_meta, 'qtd', v_qtd,
    'segundos', t.segundos, 'saldo', (select gemas from carteiras where user_id = uid));
end $$;
revoke execute on function public.registrar_leitura(bigint, int, int, boolean) from anon, public;
grant execute on function public.registrar_leitura(bigint, int, int, boolean) to authenticated;

-- quanto falta para o próximo prêmio (mostra no fim do capítulo)
create or replace function public.estado_leitura()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'ativo', coalesce((select valor from configuracoes where chave = 'leitura_gemas_ativo'), 'true') = 'true',
    'qtd', cfg_num('leitura_gemas_qtd', 3),
    'faltam', coalesce((select greatest(leitura_meta - leitura_seq, 0) from carteiras where user_id = auth.uid()), cfg_num('leitura_caps_min', 3)::int),
    'meta', coalesce((select leitura_meta from carteiras where user_id = auth.uid()), cfg_num('leitura_caps_min', 3)::int));
$$;
grant execute on function public.estado_leitura() to authenticated;

-- resumo para o painel (só admin)
create or replace function public.leitura_resumo()
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if not public.eh_admin() then raise exception 'Somente administradores'; end if;
  return json_build_object(
    'validas_7d', (select count(*) from tempo_leitura where valida and atualizado_em > now() - interval '7 days'),
    'recusadas_7d', (select count(*) from tempo_leitura where not valida and motivo is not null and atualizado_em > now() - interval '7 days'),
    'gemas_7d', (select coalesce(sum(qtd), 0) from transacoes_gemas where motivo like 'Leitura:%' and created_at > now() - interval '7 days'),
    'tempo_medio', (select coalesce(round(avg(segundos)), 0) from tempo_leitura where valida and atualizado_em > now() - interval '30 days'),
    'tempo_total_h', (select coalesce(round(sum(segundos) / 3600.0, 1), 0) from tempo_leitura where atualizado_em > now() - interval '7 days'),
    'top', (select coalesce(json_agg(x), '[]') from (
        select p.nome, p.email, sum(t.segundos) as segundos, count(*) filter (where t.valida) as caps
          from tempo_leitura t join perfis p on p.id = t.user_id
         where t.atualizado_em > now() - interval '7 days'
         group by p.id, p.nome, p.email order by sum(t.segundos) desc limit 8) x),
    'obras', (select coalesce(json_agg(y), '[]') from (
        select o.titulo, round(avg(t.segundos)) as medio, count(*) as leituras
          from tempo_leitura t join obras o on o.id = t.obra_id
         where t.valida and t.atualizado_em > now() - interval '30 days'
         group by o.id, o.titulo order by count(*) desc limit 8) y));
end $$;
grant execute on function public.leitura_resumo() to authenticated;
