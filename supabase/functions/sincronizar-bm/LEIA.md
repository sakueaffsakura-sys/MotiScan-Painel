# sincronizar-bm (Edge Function)

Puxa os capítulos novos do Better Mangá para as obras já importadas na MotiScan.

- Roda sozinha a cada 15 minutos (agendador `pg_cron`, tarefa `sincronizar-better-manga`, que chama `disparar_sync_bm()`).
- O painel tem o botão **Sincronizar agora** (função `sincronizar_bm_agora()`, só admin) e a chave para ligar/desligar (`configuracoes.bm_sync_ativo`).
- Só confere de fato as obras em que o Better Mangá tem mais capítulos do que a MotiScan; copia só os que faltam.
- O resultado da última rodada fica em `configuracoes.bm_sync_ultimo`.
- A função só aceita chamadas com a chave guardada na tabela privada `segredos`.

O código publicado está no Supabase (Edge Functions › sincronizar-bm).
