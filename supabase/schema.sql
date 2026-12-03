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
