// Sincronização automática: puxa os capítulos novos do Better Mangá para as obras já importadas na MotiScan.
// Chamada pelo agendador do banco (a cada 15 min) e pelo botão "Sincronizar agora" do painel.
//
// Como funciona (rápido e sem baixar o que já existe):
//  1. compara o total de capítulos de cada obra (MotiScan × Better Mangá);
//  2. nas obras diferentes (ou em todas, no "Sincronizar agora"), compara os IDs dos capítulos — só os IDs, sem páginas;
//  3. baixa as páginas só dos capítulos que faltam e grava em lotes;
//  4. avisa no resumo as obras que sumiram do Better Mangá e os capítulos que foram apagados lá (não apaga nada aqui).
import { createClient } from "npm:@supabase/supabase-js@2";

const BM_URL = "https://olaqyjeicgopgolgidig.supabase.co";
const BM_KEY = "sb_publishable_SJco4f_-TAVlgsJkGNIhNQ_VI40Ubey";
// a função tem ~150 s no total: para de começar trabalho novo aos 110 s e deixa o resto para a próxima rodada
const LIMITE_MS = 110_000;
const PAGINA = 1000; // linhas por consulta (limite do PostgREST)

const json = (d: unknown, status = 200) =>
  new Response(JSON.stringify(d), { status, headers: { "Content-Type": "application/json" } });

// repete consultas que falham por instabilidade (rede / 5xx) antes de desistir
async function tentar<T>(fn: () => Promise<{ data: T | null; error: any }>, vezes = 3): Promise<T> {
  let ultimo: any;
  for (let i = 0; i < vezes; i++) {
    const { data, error } = await fn();
    if (!error) return data as T;
    ultimo = error;
    await new Promise((r) => setTimeout(r, 600 * (i + 1)));
  }
  throw ultimo;
}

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
  const tempoAcabando = () => Date.now() - inicio > LIMITE_MS;
  try {
    // obras importadas + quantos capítulos cada uma tem (contagem pelo índice, sem ler as páginas)
    const obras = await tentar<any[]>(() => moti.rpc("bm_obras_contagem"));
    const mapa = new Map((obras ?? []).map((o: any) => [String(o.bettermanga_id), o]));
    const ids = [...mapa.keys()];

    // 1) total de capítulos de cada obra no Better Mangá (uma consulta por 100 obras)
    const pendentes: any[] = [];
    const vistas = new Set<string>();
    for (let i = 0; i < ids.length; i += 100) {
      const data = await tentar<any[]>(() => bm.from("series").select("id, chapter_count").in("id", ids.slice(i, i + 100)));
      for (const s of data ?? []) {
        vistas.add(String(s.id));
        const o: any = mapa.get(String(s.id));
        if (!o) continue;
        const nosso = Number(o.caps) || 0;
        if (tudo || s.chapter_count == null || s.chapter_count !== nosso) {
          pendentes.push({ ...o, faltam: (s.chapter_count ?? 0) - nosso });
        }
      }
    }
    const sumiram = ids.filter((id) => !vistas.has(id)).map((id) => mapa.get(id)?.titulo).filter(Boolean);
    // as que estão mais atrasadas primeiro
    pendentes.sort((a, b) => b.faltam - a.faltam);

    let novos = 0, adiadas = 0, verificadas = 0;
    const obrasNovas: string[] = [];
    const apagadosNoBM: string[] = [];
    const falhas: string[] = [];

    // 2) por grupos de obras: compara só os IDs dos capítulos
    for (let g = 0; g < pendentes.length; g += 40) {
      if (tempoAcabando()) { adiadas += pendentes.length - g; break; }
      const grupo = pendentes.slice(g, g + 40);
      try {
        const serieIds = grupo.map((o) => o.bettermanga_id);
        const doBM = new Map<string, string[]>(); // série → ids publicados
        for (let de = 0; ; de += PAGINA) {
          const data = await tentar<any[]>(() => bm.from("chapters").select("id, series_id")
            .in("series_id", serieIds).eq("published", true).order("id").range(de, de + PAGINA - 1));
          for (const c of data ?? []) {
            const k = String(c.series_id);
            if (!doBM.has(k)) doBM.set(k, []);
            doBM.get(k)!.push(String(c.id));
          }
          if (!data || data.length < PAGINA) break;
        }
        const nossos = new Map<number, Set<string>>(); // obra → ids do BM que já tem
        const obraIds = grupo.map((o) => o.id);
        for (let de = 0; ; de += PAGINA) {
          const data = await tentar<any[]>(() => moti.from("capitulos").select("obra_id, bettermanga_id")
            .in("obra_id", obraIds).not("bettermanga_id", "is", null).order("id").range(de, de + PAGINA - 1));
          for (const c of data ?? []) {
            if (!nossos.has(c.obra_id)) nossos.set(c.obra_id, new Set());
            nossos.get(c.obra_id)!.add(String(c.bettermanga_id));
          }
          if (!data || data.length < PAGINA) break;
        }

        // 3) baixa as páginas só do que falta
        for (const o of grupo) {
          if (tempoAcabando()) { adiadas++; continue; }
          verificadas++;
          try {
            const tem = nossos.get(o.id) ?? new Set<string>();
            const la = doBM.get(String(o.bettermanga_id)) ?? [];
            const laSet = new Set(la);
            const faltam = la.filter((id) => !tem.has(id));
            const apagados = [...tem].filter((id) => !laSet.has(id)).length;
            if (apagados) apagadosNoBM.push(`${o.titulo} (${apagados})`);
            let entraram = 0;
            for (let i = 0; i < faltam.length; i += 40) {
              const caps = await tentar<any[]>(() => bm.from("chapters").select("id, number, title, pages, created_at")
                .in("id", faltam.slice(i, i + 40)));
              const linhas = (caps ?? []).sort((a, b) => Number(a.number) - Number(b.number)).map((c) => ({
                obra_id: o.id, bettermanga_id: c.id, numero: c.number, titulo: c.title,
                paginas: Array.isArray(c.pages) ? c.pages.filter((u: unknown) => typeof u === "string" && u) : [],
                created_at: c.created_at,
              })).filter((l) => l.paginas.length); // capítulo sem página nenhuma fica para quando o BM terminar de subir
              if (!linhas.length) continue;
              const data = await tentar<any[]>(() => moti.from("capitulos")
                .upsert(linhas, { onConflict: "bettermanga_id", ignoreDuplicates: true }).select("id"));
              entraram += data?.length ?? 0;
            }
            if (entraram) { novos += entraram; obrasNovas.push(`${o.titulo} (+${entraram})`); }
          } catch (e) {
            // uma obra com problema não derruba a sincronização das outras
            falhas.push(`${o.titulo}: ${(e as any)?.message ?? e}`);
          }
        }
      } catch (e) {
        falhas.push(`grupo de ${grupo.length} obra(s): ${(e as any)?.message ?? e}`);
      }
    }

    const resumo: Record<string, unknown> = {
      em: new Date().toISOString(), modo: tudo ? "completo" : "rapido", conferidas: ids.length, verificadas,
      novos, obras: obrasNovas.slice(0, 30), segundos: Math.round((Date.now() - inicio) / 1000),
    };
    if (adiadas) resumo.adiadas = adiadas;
    if (apagadosNoBM.length) resumo.apagados_no_bm = apagadosNoBM.slice(0, 20);
    if (sumiram.length) resumo.sumiram_do_bm = sumiram.slice(0, 20);
    if (falhas.length) resumo.falhas = falhas.slice(0, 10);
    // só mostra "erro" no painel se nada conseguiu sincronizar
    if (falhas.length && !novos && !verificadas) resumo.erro = falhas[0];
    await moti.from("configuracoes").upsert([{ chave: "bm_sync_ultimo", valor: JSON.stringify(resumo) }]);
    return json(resumo);
  } catch (e) {
    const msg = (e as any)?.message ?? String(e);
    await moti.from("configuracoes").upsert([{ chave: "bm_sync_ultimo", valor: JSON.stringify({ em: new Date().toISOString(), erro: msg }) }]);
    return json({ erro: msg }, 500);
  }
});
