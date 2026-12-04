// Sincronização automática: puxa os capítulos novos do Better Mangá para as obras já importadas na MotiScan.
// Chamada pelo agendador do banco (a cada 15 min) e pelo botão "Sincronizar agora" do painel.
import { createClient } from "npm:@supabase/supabase-js@2";

const BM_URL = "https://olaqyjeicgopgolgidig.supabase.co";
const BM_KEY = "sb_publishable_SJco4f_-TAVlgsJkGNIhNQ_VI40Ubey";
// a função tem ~150 s no total: para de começar obras novas aos 110 s e deixa o resto para a próxima rodada
const LIMITE_MS = 110_000;

const json = (d: unknown, status = 200) =>
  new Response(JSON.stringify(d), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  const moti = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const bm = createClient(BM_URL, BM_KEY, { auth: { persistSession: false, autoRefreshToken: false } });

  // só quem tem a chave guardada no banco (agendador / função do painel) pode disparar
  const { data: seg } = await moti.from("segredos").select("valor").eq("chave", "sync_bm").maybeSingle();
  if (!seg || req.headers.get("x-chave") !== seg.valor) return json({ erro: "não autorizado" }, 401);

  const tudo = req.headers.get("x-tudo") === "1";
  const { data: ativo } = await moti.from("configuracoes").select("valor").eq("chave", "bm_sync_ativo").maybeSingle();
  if (!tudo && (ativo?.valor ?? "true") !== "true") return json({ pulado: "sincronização automática desligada" });

  const inicio = Date.now();
  try {
    const { data: obras, error: e1 } = await moti.from("obras")
      .select("id, titulo, bettermanga_id, capitulos(count)").not("bettermanga_id", "is", null).limit(5000);
    if (e1) throw e1;
    const mapa = new Map((obras ?? []).map((o: any) => [String(o.bettermanga_id), o]));
    const ids = [...mapa.keys()];

    // 1) compara o total de capítulos de cada obra (uma consulta por 100 obras)
    const pendentes: any[] = [];
    for (let i = 0; i < ids.length; i += 100) {
      const { data, error } = await bm.from("series").select("id, chapter_count").in("id", ids.slice(i, i + 100));
      if (error) throw error;
      for (const s of data ?? []) {
        const o: any = mapa.get(String(s.id));
        const nosso = o?.capitulos?.[0]?.count ?? 0;
        if (o && (tudo || s.chapter_count == null || s.chapter_count > nosso)) {
          pendentes.push({ ...o, faltam: (s.chapter_count ?? 0) - nosso });
        }
      }
    }
    // as que estão mais atrasadas primeiro
    pendentes.sort((a, b) => b.faltam - a.faltam);

    // 2) copia só os capítulos que ainda não existem na MotiScan
    let novos = 0, adiadas = 0;
    const obrasNovas: string[] = [];
    const falhas: string[] = [];
    for (const o of pendentes) {
      if (Date.now() - inicio > LIMITE_MS) { adiadas++; continue; }
      try {
        const caps: any[] = [];
        for (let de = 0; ; de += 500) {
          const { data, error } = await bm.from("chapters").select("id, number, title, pages, created_at")
            .eq("series_id", o.bettermanga_id).eq("published", true).order("number").range(de, de + 499);
          if (error) throw error;
          caps.push(...(data ?? []));
          if (!data || data.length < 500) break;
        }
        const { data: ja, error: e2 } = await moti.from("capitulos").select("bettermanga_id").eq("obra_id", o.id).limit(10000);
        if (e2) throw e2;
        const tem = new Set((ja ?? []).map((c: any) => String(c.bettermanga_id)));
        const linhas = caps.filter((c) => !tem.has(String(c.id))).map((c) => ({
          obra_id: o.id, bettermanga_id: c.id, numero: c.number, titulo: c.title,
          paginas: Array.isArray(c.pages) ? c.pages.filter((u: unknown) => typeof u === "string") : [],
          created_at: c.created_at,
        }));
        let entraram = 0;
        for (let i = 0; i < linhas.length; i += 100) {
          const { data, error } = await moti.from("capitulos")
            .upsert(linhas.slice(i, i + 100), { onConflict: "bettermanga_id", ignoreDuplicates: true }).select("id");
          if (error) throw error;
          entraram += data?.length ?? 0;
        }
        if (entraram) { novos += entraram; obrasNovas.push(`${o.titulo} (+${entraram})`); }
      } catch (e) {
        // uma obra com problema não derruba a sincronização das outras
        falhas.push(`${o.titulo}: ${(e as any)?.message ?? e}`);
      }
    }

    const resumo: Record<string, unknown> = {
      em: new Date().toISOString(), conferidas: ids.length, verificadas: pendentes.length - adiadas,
      novos, obras: obrasNovas.slice(0, 30), segundos: Math.round((Date.now() - inicio) / 1000),
    };
    if (adiadas) resumo.adiadas = adiadas;
    if (falhas.length) resumo.falhas = falhas.slice(0, 10);
    // só mostra "erro" no painel se nenhuma obra conseguiu sincronizar
    if (falhas.length && !novos && falhas.length === pendentes.length - adiadas) resumo.erro = falhas[0];
    await moti.from("configuracoes").upsert([{ chave: "bm_sync_ultimo", valor: JSON.stringify(resumo) }]);
    return json(resumo);
  } catch (e) {
    const msg = (e as any)?.message ?? String(e);
    await moti.from("configuracoes").upsert([{ chave: "bm_sync_ultimo", valor: JSON.stringify({ em: new Date().toISOString(), erro: msg }) }]);
    return json({ erro: msg }, 500);
  }
});
