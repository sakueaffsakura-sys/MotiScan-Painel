-- Lixeira de obras: apagar manda para a lixeira (some do app na hora),
-- dá para restaurar por 30 dias; só admin apaga de vez.
alter table public.obras add column if not exists apagada_em timestamptz;
alter table public.obras add column if not exists apagada_por uuid references public.perfis(id) on delete set null;
alter table public.obras add column if not exists publicacao_antes text;
create index if not exists obras_lixeira_idx on public.obras (apagada_em) where publicacao = 'lixeira';

-- a edição de moderador normalmente vai para a fila de moderação;
-- mandar para a lixeira / restaurar (pela função abaixo) passa direto
create or replace function public.obras_antes_editar()
 returns trigger language plpgsql security definer set search_path to 'public'
as $function$
declare novo jsonb; velho jsonb; dif jsonb := '{}'; ant jsonb := '{}'; k text; tipo_m text; sub text;
begin
  if public.age_como_admin() then return new; end if;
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

-- manda para a lixeira (p_restaurar=false) ou tira de lá (true). Moderador: só as obras dele.
create or replace function public.obra_lixeira(p_ids bigint[], p_restaurar boolean default false)
 returns integer language plpgsql security definer set search_path to 'public'
as $function$
declare v_qtd integer;
begin
  if not public.eh_equipe() then raise exception 'Sem permissão'; end if;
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
revoke all on function public.obra_lixeira(bigint[], boolean) from public, anon;
grant execute on function public.obra_lixeira(bigint[], boolean) to authenticated;

-- obra na lixeira continua na lixeira, mesmo se alguém aprovar uma moderação antiga dela;
-- o novo status fica guardado para quando ela for restaurada
create or replace function public.obras_lixeira_guarda()
 returns trigger language plpgsql set search_path to 'public'
as $function$
begin
  if current_setting('motiscan.lixeira', true) = '1' then return new; end if;
  if old.publicacao = 'lixeira' and new.publicacao is distinct from 'lixeira' then
    new.publicacao_antes := new.publicacao;
    new.publicacao := 'lixeira';
  end if;
  return new;
end $function$;
drop trigger if exists obras_lixeira_guarda on public.obras;
create trigger obras_lixeira_guarda before update on public.obras
  for each row execute function public.obras_lixeira_guarda();
