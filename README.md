# MotiScan-Painel

Painel administrativo da MotiScan (scan de shoujo), com login e dados no Supabase.

## Seções
- **Painel** — contadores, ações rápidas, últimas obras e fila de moderação
- **Obras** — grade de capas com filtros; cada obra tem sua página com **capítulos** (upload das páginas)
- **Usuários** — busca, troca de cargo e banimento
- **Categorias** — com contagem de obras
- **Anúncios** — banners com imagem, posição e liga/desliga
- **Ads Unity** — placements com ativo e modo de teste
- **Moderado** — abas Pendentes / Aprovados / Removidos
- **Configuração** — nome, logo, redes, aviso global e modo manutenção

Imagens (capas, páginas, banners, logo) vão para o bucket `midia` do Supabase Storage.
Se você já rodou o `schema.sql` antes, rode de novo: ele é seguro de repetir e adiciona o que falta.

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
