-- Acesso de cada moderador (o admin liga/desliga na página Equipe).
-- Chaves: publicar_direto (padrão não), apagar_obras, comentarios, importar, apk (padrão sim)
alter table public.perfis add column if not exists permissoes jsonb not null default '{}'::jsonb;

create or replace function public.mod_pode(p_chave text)
 returns boolean language sql stable security definer set search_path to 'public'
as $$
  select public.eh_admin() or (public.eh_equipe() and coalesce(
    (select (p.permissoes ->> p_chave)::boolean from public.perfis p where p.id = auth.uid()),
    p_chave <> 'publicar_direto'));
$$;
-- quem não precisa passar pela fila de moderação: admin, servidor (cron) ou moderador com "publicar_direto"
create or replace function public.sem_aprovacao()
 returns boolean language sql stable security definer set search_path to 'public'
as $$ select public.age_como_admin() or public.mod_pode('publicar_direto'); $$;

-- filas de moderação passam a respeitar "publicar_direto"
create or replace function public.caps_antes_inserir()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
begin
  new.criado_por := coalesce(new.criado_por, auth.uid());
  if not public.sem_aprovacao() then new.publicado := false; end if;
  return new;
end $function$;

create or replace function public.caps_depois_inserir()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
begin
  if not public.sem_aprovacao() then
    insert into public.moderacao (tipo, obra_id, capitulo_id, enviado_por, titulo, subtitulo)
    select 'capitulo', new.obra_id, new.id, auth.uid(), o.titulo, 'Capítulo ' || trim(to_char(new.numero, 'FM999999990.##'), '.')
    from public.obras o where o.id = new.obra_id;
  end if;
  return new;
end $function$;

create or replace function public.caps_antes_editar()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
declare novo jsonb; velho jsonb; dif jsonb := '{}'; ant jsonb := '{}'; k text;
begin
  if public.sem_aprovacao() then return new; end if;
  if old.criado_por = auth.uid() and not old.publicado
     and exists (select 1 from public.moderacao m where m.capitulo_id = old.id and m.status = 'pendente') then
    new.publicado := false; return new;
  end if;
  novo := to_jsonb(new) - array['id','created_at','criado_por','obra_id','bettermanga_id','miniatura'];
  velho := to_jsonb(old);
  for k in select jsonb_object_keys(novo) loop
    if novo->k is distinct from velho->k then
      dif := dif || jsonb_build_object(k, novo->k);
      ant := ant || jsonb_build_object(k, velho->k);
    end if;
  end loop;
  if dif = '{}' then return null; end if;
  insert into public.moderacao (tipo, obra_id, capitulo_id, enviado_por, titulo, subtitulo, dados, antes)
  select 'edicao', old.obra_id, old.id, auth.uid(), o.titulo,
         'Capítulo ' || trim(to_char(old.numero, 'FM999999990.##'), '.') || ' editado (' || (select string_agg(x, ', ') from jsonb_object_keys(dif) x) || ')', dif, ant
  from public.obras o where o.id = old.obra_id;
  return null;
end $function$;

create or replace function public.obras_antes_inserir()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
begin
  new.criado_por := coalesce(new.criado_por, auth.uid());
  if not public.age_como_admin() then
    -- importar do Better Mangá é só para administradores
    if new.bettermanga_id is not null then raise exception 'Somente administradores podem importar do Better Mangá'; end if;
    if not public.sem_aprovacao() then new.publicacao := 'rascunho'; end if;
  end if;
  return new;
end $function$;

create or replace function public.obras_depois_inserir()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
begin
  if not public.sem_aprovacao() then
    insert into public.moderacao (tipo, obra_id, enviado_por, titulo, subtitulo)
    values ('obra', new.id, auth.uid(), new.titulo, 'Nova obra');
  end if;
  return new;
end $function$;

create or replace function public.obras_antes_editar()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
declare novo jsonb; velho jsonb; dif jsonb := '{}'; ant jsonb := '{}'; k text; tipo_m text; sub text;
begin
  if public.sem_aprovacao() then return new; end if;
  if current_setting('motiscan.lixeira', true) = '1' then return new; end if;
  -- obra nova do próprio moderador, ainda esperando aprovação: pode mexer à vontade
  if old.criado_por = auth.uid() and old.publicacao = 'rascunho'
     and exists (select 1 from public.moderacao m where m.obra_id = old.id and m.tipo = 'obra' and m.status = 'pendente') then
    new.publicacao := 'rascunho';
    return new;
  end if;
  novo := to_jsonb(new) - array['id','created_at','criado_por','visualizacoes','anilist_id','bettermanga_id'];
  velho := to_jsonb(old);
  for k in select jsonb_object_keys(novo) loop
    if novo->k is distinct from velho->k then
      dif := dif || jsonb_build_object(k, novo->k);
      ant := ant || jsonb_build_object(k, velho->k);
    end if;
  end loop;
  if dif = '{}' then return null; end if;
  if (select bool_and(x in ('capa_url','banner_url')) from jsonb_object_keys(dif) x) then
    tipo_m := 'capa'; sub := case when dif ? 'capa_url' then 'Capa atualizada' else 'Banner atualizado' end;
  else
    tipo_m := 'edicao'; sub := 'Editado (' || (select string_agg(x, ', ') from jsonb_object_keys(dif) x) || ')';
  end if;
  insert into public.moderacao (tipo, obra_id, enviado_por, titulo, subtitulo, dados, antes)
  values (tipo_m, old.id, auth.uid(), old.titulo, sub, dif, ant);
  return null; -- não aplica agora
end $function$;

-- lixeira: moderador só apaga se tiver "apagar_obras"
create or replace function public.obra_lixeira(p_ids bigint[], p_restaurar boolean default false)
 returns integer language plpgsql security definer set search_path to 'public'
as $function$
declare v_qtd integer;
begin
  if not public.eh_equipe() then raise exception 'Sem permissão'; end if;
  if not public.mod_pode('apagar_obras') then raise exception 'Seu acesso não permite apagar obras. Fale com um admin.'; end if;
  perform set_config('motiscan.lixeira', '1', true);
  if p_restaurar then
    update public.obras o set publicacao = coalesce(nullif(o.publicacao_antes, 'lixeira'), 'rascunho'),
           publicacao_antes = null, apagada_em = null, apagada_por = null
     where o.id = any(p_ids) and o.publicacao = 'lixeira' and public.pode_mexer_obra(o.id);
  else
    update public.obras o set publicacao_antes = o.publicacao, publicacao = 'lixeira',
           apagada_em = now(), apagada_por = auth.uid()
     where o.id = any(p_ids) and o.publicacao <> 'lixeira' and public.pode_mexer_obra(o.id);
  end if;
  get diagnostics v_qtd = row_count;
  perform set_config('motiscan.lixeira', '0', true);
  return v_qtd;
end $function$;

-- comentários: moderador só apaga se tiver "comentarios"
drop policy if exists apagar on public.comentarios;
create policy apagar on public.comentarios for delete to authenticated
  using (user_id = (select auth.uid()) or (select public.eh_admin())
         or ((select public.mod_pode('comentarios')) and public.pode_mexer_obra(obra_id)));
create or replace function public.comentarios_contagem(p_ids bigint[])
 returns table(obra_id bigint, total integer, semana integer)
 language sql stable security definer set search_path to 'public'
as $$
  select k.obra_id, count(*)::int, count(*) filter (where k.created_at > now() - interval '7 days')::int
    from public.comentarios k
   where k.obra_id = any(p_ids) and public.pode_mexer_obra(k.obra_id) and public.mod_pode('comentarios')
   group by k.obra_id;
$$;
create or replace function public.comentarios_novos(p_desde timestamptz)
 returns integer language sql stable security definer set search_path to 'public'
as $$
  select case when not public.mod_pode('comentarios') then 0 else (
    select count(*)::int from public.comentarios k join public.obras o on o.id = k.obra_id
     where k.created_at > p_desde and (public.eh_admin() or o.criado_por = auth.uid())
       and (k.user_id is distinct from auth.uid())) end;
$$;

-- página Equipe: admin vê cada pessoa da equipe com números
create or replace function public.equipe_resumo()
 returns json language plpgsql stable security definer set search_path to 'public'
as $function$
begin
  if not public.eh_admin() then raise exception 'Apenas administradores'; end if;
  return coalesce((select json_agg(json_build_object(
      'id', p.id, 'nome', p.nome, 'email', p.email, 'cargo', p.cargo, 'banido', p.banido, 'permissoes', p.permissoes,
      'obras', (select count(*) from obras o where o.criado_por = p.id and o.publicacao <> 'lixeira'),
      'capitulos', (select count(*) from capitulos c where c.criado_por = p.id),
      'pendentes', (select count(*) from moderacao m where m.enviado_por = p.id and m.status = 'pendente'),
      'ultimo_envio', (select max(m.created_at) from moderacao m where m.enviado_por = p.id))
      order by (p.cargo = 'admin') desc, p.nome)
    from perfis p where p.cargo in ('admin', 'moderador')), '[]'::json);
end $function$;
revoke all on function public.equipe_resumo() from public, anon;
grant execute on function public.equipe_resumo() to authenticated;
revoke all on function public.mod_pode(text) from public, anon;
grant execute on function public.mod_pode(text) to authenticated;
revoke all on function public.sem_aprovacao() from public, anon;
grant execute on function public.sem_aprovacao() to authenticated;
