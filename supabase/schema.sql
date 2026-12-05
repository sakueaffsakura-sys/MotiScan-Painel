-- MotiScan Painel — esquema do Supabase
-- Rode este arquivo inteiro no SQL Editor do seu projeto Supabase.

-- Perfis (ligados aos usuários do Supabase Auth)
create table if not exists public.perfis (
  id uuid primary key references auth.users(id) on delete cascade,
  nome text,
  email text,
  cargo text not null default 'leitor' check (cargo in ('leitor','moderador','admin')),
  created_at timestamptz not null default now()
);

create table if not exists public.categorias (
  id bigint generated always as identity primary key,
  nome text not null unique,
  created_at timestamptz not null default now()
);

create table if not exists public.obras (
  id bigint generated always as identity primary key,
  titulo text not null,
  descricao text,
  capa_url text,
  categoria_id bigint references public.categorias(id) on delete set null,
  status text not null default 'em_andamento' check (status in ('em_andamento','completo','hiato')),
  created_at timestamptz not null default now()
);

create table if not exists public.anuncios (
  id bigint generated always as identity primary key,
  titulo text not null,
  link text,
  imagem_url text,
  ativo boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.ads_unity (
  id bigint generated always as identity primary key,
  game_id text not null,
  placement_id text not null,
  tipo text not null default 'interstitial' check (tipo in ('banner','interstitial','rewarded')),
  ativo boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.moderacao (
  id bigint generated always as identity primary key,
  tipo text not null default 'comentario',
  conteudo text,
  status text not null default 'pendente' check (status in ('pendente','aprovado','removido')),
  created_at timestamptz not null default now()
);

create table if not exists public.configuracoes (
  chave text primary key,
  valor text
);

-- Cria o perfil automaticamente quando alguém se cadastra
create or replace function public.criar_perfil() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.perfis (id, email, nome) values (new.id, new.email, split_part(new.email,'@',1))
  on conflict (id) do nothing;
  return new;
end $$;

drop trigger if exists ao_criar_usuario on auth.users;
create trigger ao_criar_usuario after insert on auth.users
  for each row execute function public.criar_perfil();

-- Função: o usuário logado é admin?
create or replace function public.eh_admin() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.perfis where id = auth.uid() and cargo = 'admin');
$$;

-- Segurança: só admins acessam o painel
do $$
declare t text;
begin
  foreach t in array array['perfis','categorias','obras','anuncios','ads_unity','moderacao','configuracoes'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('drop policy if exists admin_tudo on public.%I', t);
    execute format('create policy admin_tudo on public.%I for all using (public.eh_admin()) with check (public.eh_admin())', t);
  end loop;
end $$;

-- Cada usuário pode ler o próprio perfil (necessário para o login checar o cargo)
drop policy if exists ler_proprio on public.perfis;
create policy ler_proprio on public.perfis for select using (id = auth.uid());

-- DEPOIS de criar sua conta em Authentication > Users, torne-a admin:
-- update public.perfis set cargo = 'admin' where email = 'SEU_EMAIL_AQUI';

-- ===================== v2: páginas completas =====================
alter table public.obras add column if not exists autor text;
alter table public.obras add column if not exists destaque boolean not null default false;
alter table public.perfis add column if not exists banido boolean not null default false;
alter table public.anuncios add column if not exists posicao text not null default 'topo';
alter table public.ads_unity add column if not exists modo_teste boolean not null default false;
alter table public.moderacao add column if not exists autor text;
alter table public.moderacao add column if not exists obra_id bigint references public.obras(id) on delete set null;

create table if not exists public.capitulos (
  id bigint generated always as identity primary key,
  obra_id bigint not null references public.obras(id) on delete cascade,
  numero numeric not null,
  titulo text,
  paginas text[] not null default '{}',
  created_at timestamptz not null default now()
);
alter table public.capitulos enable row level security;
drop policy if exists admin_tudo on public.capitulos;
create policy admin_tudo on public.capitulos for all using (public.eh_admin()) with check (public.eh_admin());

-- Bucket público para capas, páginas e banners
insert into storage.buckets (id, name, public) values ('midia','midia', true) on conflict (id) do nothing;
drop policy if exists midia_admin on storage.objects;
create policy midia_admin on storage.objects for all
  using (bucket_id = 'midia' and public.eh_admin()) with check (bucket_id = 'midia' and public.eh_admin());
drop policy if exists midia_ler on storage.objects;
create policy midia_ler on storage.objects for select using (bucket_id = 'midia');

-- ===== Números do app para o painel (só equipe/admin) =====
create or replace function public.estatisticas_app()
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if not (select eh_admin()) then raise exception 'Somente administradores'; end if;
  return json_build_object(
    'leitores', (select count(*) from perfis),
    'novos_7d', (select count(*) from perfis where created_at > now() - interval '7 days'),
    'salvos', (select count(*) from favoritos),
    'alertas', (select count(*) from favoritos where alertas),
    'lendo', (select count(*) from leituras),
    'ativos_7d', (select count(distinct user_id) from leituras where atualizado_em > now() - interval '7 days'),
    'curtidas', (select count(*) from avaliacoes where valor > 0),
    'nao_curtidas', (select count(*) from avaliacoes where valor < 0),
    'top_salvas', coalesce((select json_agg(t) from (
        select o.id, o.titulo, o.capa_url, count(*) as n from favoritos f join obras o on o.id = f.obra_id
        group by o.id order by n desc limit 5) t), '[]'::json),
    'top_curtidas', coalesce((select json_agg(t) from (
        select o.id, o.titulo, o.capa_url, count(*) filter (where a.valor > 0) as n, count(*) filter (where a.valor < 0) as neg
        from avaliacoes a join obras o on o.id = a.obra_id
        group by o.id order by n desc, neg asc limit 5) t), '[]'::json)
  );
end $$;

create or replace function public.estatisticas_obra(p_obra bigint)
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if not (select eh_equipe()) then raise exception 'Somente a equipe'; end if;
  return json_build_object(
    'salvos', (select count(*) from favoritos where obra_id = p_obra),
    'alertas', (select count(*) from favoritos where obra_id = p_obra and alertas),
    'lendo', (select count(*) from leituras where obra_id = p_obra),
    'curtidas', (select count(*) from avaliacoes where obra_id = p_obra and valor > 0),
    'nao_curtidas', (select count(*) from avaliacoes where obra_id = p_obra and valor < 0)
  );
end $$;
revoke execute on function public.estatisticas_app() from public, anon;
revoke execute on function public.estatisticas_obra(bigint) from public, anon;
grant execute on function public.estatisticas_app() to authenticated;
grant execute on function public.estatisticas_obra(bigint) to authenticated;

-- ===== Gemas e capítulos pagos (aplicado como migration "gemas_e_capitulos_pagos") =====
-- capitulos.preco; tabelas carteiras, desbloqueios, transacoes_gemas, pacotes_gemas;
-- páginas só via capitulo_paginas(); caps_equipe(), desbloquear(), dar_gemas(), definir_precos().
-- (ver o histórico de migrations do Supabase para o SQL completo)
-- Correção (04/12): a leitura pública de capitulos voltou (o bloqueio por coluna escondia as obras).
-- As páginas de capítulos pagos agora ficam em capitulos_pagos (sem acesso público), movidas pelo
-- gatilho zz_caps_paginas; miniatura virou coluna comum; caps_equipe() devolve JSON com as páginas.
-- Correção (04/12): eh_admin() agora ignora admins banidos (migration "eh_admin_respeita_banido").
-- Melhoria (04/12): uma política de leitura por tabela (obras, capitulos, anuncios, vitrine, pacotes_gemas,
-- moderacao), índice vitrine(obra_id) e desbloquear() só cobra capítulo de obra publicada
-- (migration "desempenho_politicas_e_desbloquear").
-- A função sincronizar-bm tem o código em supabase/functions/sincronizar-bm/index.ts (versão 2).
-- Yaoi (04/12): coluna obras.publico ('shoujo' | 'yaoi') e categoria "Yaoi" (migration "obras_publico_shoujo_yaoi").
-- Atividade (05/12): função painel_atividade(dias) para o gráfico do Painel e o resumo de Gemas
-- + índices em created_at (migration "painel_atividade").
-- Moderador (05/12): cada moderador só vê/edita as obras e capítulos que ele enviou; função pode_mexer_obra();
-- caps_equipe, capitulo_paginas e estatisticas_obra respeitam o dono (migration "moderador_so_obras_proprias").
-- 05/12: capitulos.publicar_em + publicar_agendados() (cron a cada minuto), leitor_ficha(), caps_equipe com
-- publicar_em e nº de comentários (migrations "agendar_capitulos_e_ficha_leitor" e "caps_equipe_com_agendamento").

-- Lixeira de obras (apagar → lixeira por 30 dias, restaurar, admin apaga de vez): ver supabase/lixeira_obras.sql
-- Comentários para a equipe (contagem por obra e novos; moderador só as obras dele): ver supabase/comentarios_moderador.sql
-- Acesso por moderador (perfis.permissoes, mod_pode, sem_aprovacao, equipe_resumo): ver supabase/permissoes_moderador.sql
-- Criar conta de moderador pelo painel: ver supabase/criar_moderador.sql
-- Perfis de leitura, fotos de perfil e mural: ver supabase/perfis_leitor.sql
-- Algoritmos (busca, recomendar, em_alta, painel_prioridades, obras_parecidas): ver supabase/algoritmos.sql
