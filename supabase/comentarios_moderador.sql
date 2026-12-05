-- Comentários para a equipe: quantos comentários cada obra tem e quantos chegaram desde uma data.
-- Moderador conta só as obras que ele enviou; admin conta todas.
create or replace function public.comentarios_contagem(p_ids bigint[])
 returns table(obra_id bigint, total integer, semana integer)
 language sql stable security definer set search_path to 'public'
as $$
  select k.obra_id, count(*)::int, count(*) filter (where k.created_at > now() - interval '7 days')::int
    from public.comentarios k
   where k.obra_id = any(p_ids) and public.pode_mexer_obra(k.obra_id)
   group by k.obra_id;
$$;
create or replace function public.comentarios_novos(p_desde timestamptz)
 returns integer language sql stable security definer set search_path to 'public'
as $$
  select case when not public.eh_equipe() then 0 else (
    select count(*)::int from public.comentarios k join public.obras o on o.id = k.obra_id
     where k.created_at > p_desde and (public.eh_admin() or o.criado_por = auth.uid())
       and (k.user_id is distinct from auth.uid())) end;
$$;
revoke all on function public.comentarios_contagem(bigint[]) from public, anon;
revoke all on function public.comentarios_novos(timestamptz) from public, anon;
grant execute on function public.comentarios_contagem(bigint[]) to authenticated;
grant execute on function public.comentarios_novos(timestamptz) to authenticated;
