-- Comentários no fim de cada capítulo (app). Rode no SQL Editor do Supabase se ainda não existir.
create table if not exists public.comentarios (
  id bigint generated always as identity primary key,
  capitulo_id bigint not null references public.capitulos(id) on delete cascade,
  obra_id bigint not null references public.obras(id) on delete cascade,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  autor_nome text,
  autor_equipe boolean not null default false,
  texto text not null check (char_length(trim(texto)) between 1 and 800),
  created_at timestamptz not null default now()
);
create index if not exists comentarios_cap_idx on public.comentarios (capitulo_id, created_at desc);
create index if not exists comentarios_user_idx on public.comentarios (user_id, created_at desc);
create index if not exists comentarios_obra_idx on public.comentarios (obra_id);
alter table public.comentarios enable row level security;

-- antes de gravar: confere quem é, se a obra aceita comentários e limita o ritmo (anti-spam)
create or replace function public.comentarios_antes() returns trigger
language plpgsql security definer set search_path = public as $$
declare p record; o record;
begin
  select nome, email, cargo, banido into p from perfis where id = auth.uid();
  if auth.uid() is null or p is null then raise exception 'Entre na sua conta para comentar'; end if;
  if p.banido then raise exception 'Sua conta não pode comentar'; end if;
  select ob.id, ob.comentarios, ob.publicacao into o from capitulos c join obras ob on ob.id = c.obra_id where c.id = new.capitulo_id and c.publicado;
  if o.id is null or o.publicacao <> 'publicado' then raise exception 'Capítulo indisponível'; end if;
  if o.comentarios is false then raise exception 'Os comentários estão fechados nesta obra'; end if;
  if (select count(*) from comentarios where user_id = auth.uid() and created_at > now() - interval '1 minute') >= 4 then
    raise exception 'Calma! Espere um pouquinho antes de comentar de novo';
  end if;
  new.user_id := auth.uid();
  new.obra_id := o.id;
  new.texto := trim(new.texto);
  new.autor_nome := coalesce(nullif(trim(p.nome), ''), split_part(p.email, '@', 1), 'Leitor');
  new.autor_equipe := p.cargo in ('admin', 'moderador');
  new.created_at := now();
  return new;
end $$;
drop trigger if exists comentarios_antes on public.comentarios;
create trigger comentarios_antes before insert on public.comentarios for each row execute function public.comentarios_antes();

-- quem pode o quê: todos leem; quem está logado comenta; apaga o autor, admin ou o moderador dono da obra
drop policy if exists ler on public.comentarios;
create policy ler on public.comentarios for select to anon, authenticated using (true);
drop policy if exists comentar on public.comentarios;
create policy comentar on public.comentarios for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists apagar on public.comentarios;
create policy apagar on public.comentarios for delete to authenticated
  using (user_id = (select auth.uid()) or (select public.eh_admin()) or (select public.pode_mexer_obra(obra_id)));
