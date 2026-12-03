# MotiScan-Painel

Painel administrativo da MotiScan (scan de shoujo), com login e dados no Supabase.

## Seções
Painel (resumo + ações rápidas), Obras, Usuários, Categorias, Anúncios, Ads Unity, Moderado e Configuração.

## Como configurar
1. Crie um projeto em [supabase.com](https://supabase.com).
2. No **SQL Editor**, cole e rode `supabase/schema.sql`.
3. Em **Authentication > Users**, crie sua conta (e-mail + senha).
4. No SQL Editor, torne a conta admin:
   ```sql
   update public.perfis set cargo = 'admin' where email = 'seu@email.com';
   ```
5. Em `js/config.js`, coloque a **Project URL** e a **anon key** (Project Settings > API).
6. Publique a pasta (GitHub Pages, Vercel, Netlify…) ou abra com um servidor local.

Só contas com cargo `admin` conseguem entrar; as regras de segurança (RLS) bloqueiam o resto.
