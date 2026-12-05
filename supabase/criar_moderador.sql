-- Admin cria a conta do moderador direto no painel (e-mail já confirmado, entra na hora)
create or replace function public.criar_moderador(p_email text, p_senha text, p_nome text, p_permissoes jsonb default '{}'::jsonb)
 returns uuid language plpgsql security definer set search_path to 'public'
as $function$
declare uid uuid; e text := lower(trim(p_email)); n text := nullif(trim(coalesce(p_nome, '')), '');
begin
  if not public.eh_admin() then raise exception 'Apenas administradores podem criar contas de moderador'; end if;
  uid := public.criar_conta(e, p_senha, n);
  insert into public.perfis (id, nome, email, cargo, permissoes)
  values (uid, n, e, 'moderador', coalesce(p_permissoes, '{}'::jsonb))
  on conflict (id) do update set cargo = 'moderador', nome = coalesce(excluded.nome, perfis.nome),
    email = excluded.email, permissoes = excluded.permissoes, banido = false;
  return uid;
end $function$;
revoke all on function public.criar_moderador(text, text, text, jsonb) from public, anon;
grant execute on function public.criar_moderador(text, text, text, jsonb) to authenticated;
