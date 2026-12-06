package com.motiscan.app.dados

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Sessão de login guardada no aparelho. */
@Serializable
data class Sessao(
    val access_token: String,
    val refresh_token: String,
    val expires_at: Long,
    val user_id: String,
    val email: String? = null,
)

class ErroApi(val codigo: Int, mensagem: String) : Exception(mensagem)

/** Cliente do Supabase (REST + Auth), feito direto com OkHttp. */
object Api {
    const val URL = "https://hrafsdtarqqtvcqnvukb.supabase.co"
    const val CHAVE = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImhyYWZzZHRhcnFxdHZjcW52dWtiIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU4MTc0OTksImV4cCI6MjExMTM5MzQ5OX0.-f_u1Ldsb13lEx3OWSlrhBegJjpFBK-TnFDrkIA5nj0"

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        isLenient = true
    }

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private val tipoJson = "application/json".toMediaType()
    private var prefs: SharedPreferences? = null
    private val trava = Mutex()

    @Volatile
    var sessao: Sessao? = null
        private set

    fun iniciar(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("moti_sessao", Context.MODE_PRIVATE)
        prefs = p
        sessao = p.getString("sessao", null)?.let { txt -> runCatching { json.decodeFromString<Sessao>(txt) }.getOrNull() }
    }

    private fun guardar(s: Sessao?) {
        sessao = s
        val ed = prefs?.edit() ?: return
        if (s == null) ed.remove("sessao") else ed.putString("sessao", json.encodeToString(s))
        ed.apply()
    }

    private fun agora() = System.currentTimeMillis() / 1000

    /** Token do usuário (renova sozinho quando está para vencer) ou a chave pública. */
    private suspend fun tokenAtual(forcar: Boolean = false): String {
        val s = sessao ?: return CHAVE
        if (!forcar && s.expires_at - agora() > 60) return s.access_token
        trava.withLock {
            val s2 = sessao
            // forçado: só renova se ninguém renovou enquanto esperávamos a trava
            if (s2 != null && (s2.expires_at - agora() <= 60 || (forcar && s2.access_token == s.access_token))) {
                try {
                    renovar(s2.refresh_token)
                } catch (e: ErroApi) {
                    if (e.codigo in 400..499) guardar(null)
                } catch (_: Exception) {
                }
            }
        }
        return sessao?.access_token ?: CHAVE
    }

    suspend fun pedir(
        metodo: String,
        caminho: String,
        consulta: List<Pair<String, String>> = emptyList(),
        corpo: String? = null,
        extras: Map<String, String> = emptyMap(),
        comLogin: Boolean = true,
    ): Pair<String, Headers> {
        val token = if (comLogin) tokenAtual() else CHAVE
        try {
            return executarComNovaTentativa(metodo, caminho, consulta, corpo, extras, token)
        } catch (e: ErroApi) {
            // token recusado (relógio do celular errado, sessão renovada em outro lugar…):
            // renova uma vez e tenta de novo, em vez de deixar a tela com erro
            if (e.codigo != 401 || !comLogin || sessao == null) throw e
            return executar(metodo, caminho, consulta, corpo, extras, tokenAtual(forcar = true))
        }
    }

    /**
     * Leituras (GET) e chamadas de leitura tentam de novo quando a internet oscila ou o servidor responde 5xx/429:
     * até 2 vezes, esperando um pouco mais a cada vez. Gravações (POST/PATCH/DELETE) não repetem, para não duplicar.
     */
    private suspend fun executarComNovaTentativa(
        metodo: String, caminho: String, consulta: List<Pair<String, String>>, corpo: String?,
        extras: Map<String, String>, token: String,
    ): Pair<String, Headers> {
        val podeRepetir = metodo == "GET"
        var espera = 500L
        repeat(2) {
            try {
                return executar(metodo, caminho, consulta, corpo, extras, token)
            } catch (e: ErroApi) {
                if (!podeRepetir || (e.codigo < 500 && e.codigo != 429)) throw e
            } catch (e: java.io.IOException) {
                if (!podeRepetir) throw e
            }
            kotlinx.coroutines.delay(espera); espera *= 3
        }
        return executar(metodo, caminho, consulta, corpo, extras, token)
    }

    private suspend fun executar(
        metodo: String, caminho: String, consulta: List<Pair<String, String>>, corpo: String?,
        extras: Map<String, String>, token: String,
    ): Pair<String, Headers> {
        val construtor = (URL + caminho).toHttpUrl().newBuilder()
        consulta.forEach { (k, v) -> construtor.addQueryParameter(k, v) }
        val body: RequestBody? = when {
            corpo != null -> corpo.toRequestBody(tipoJson)
            metodo == "POST" || metodo == "PATCH" -> "{}".toRequestBody(tipoJson)
            else -> null
        }
        val req = Request.Builder()
            .url(construtor.build())
            .method(metodo, body)
            .header("apikey", CHAVE)
            .header("Authorization", "Bearer $token")
            .apply { extras.forEach { (k, v) -> header(k, v) } }
            .build()
        return withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw ErroApi(r.code, mensagemErro(txt, r.code))
                txt to r.headers
            }
        }
    }

    /** Envia um arquivo para o armazenamento (bucket "midia") e devolve o link público. */
    suspend fun enviarArquivo(caminho: String, bytes: ByteArray, tipo: String): String {
        val token = tokenAtual()
        val req = Request.Builder()
            .url("$URL/storage/v1/object/midia/$caminho")
            .post(bytes.toRequestBody(tipo.toMediaType()))
            .header("apikey", CHAVE)
            .header("Authorization", "Bearer $token")
            .header("x-upsert", "false")
            .header("cache-control", "max-age=31536000")
            .build()
        withContext(Dispatchers.IO) {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw ErroApi(r.code, mensagemErro(r.body?.string().orEmpty(), r.code))
            }
        }
        return "$URL/storage/v1/object/public/midia/$caminho"
    }

    private fun mensagemErro(txt: String, codigo: Int): String = runCatching {
        val o = json.parseToJsonElement(txt).jsonObject
        listOf("msg", "message", "error_description", "error")
            .firstNotNullOfOrNull { o[it]?.jsonPrimitive?.contentOrNull } ?: "Erro $codigo"
    }.getOrDefault("Erro $codigo")

    // a leitura do JSON roda fora da tela (listas grandes não travam a rolagem)
    /** Com "esconder +18" ligado, as listas de obras não trazem as +18 (uma obra pedida pelo id abre normal). */
    fun filtro18(alvo: String, q: List<Pair<String, String>>): List<Pair<String, String>> =
        if (Prefs.ocultar18 && (alvo == "obras" || alvo == "buscar_obras") && q.none { it.first == "id" && (it.second.startsWith("eq.") || it.second.startsWith("in.")) })
            q + ("classificacao" to "neq.18") else q

    suspend inline fun <reified T> lista(tabela: String, vararg q: Pair<String, String>): List<T> {
        val txt = pedir("GET", "/rest/v1/$tabela", filtro18(tabela, q.toList())).first
        return withContext(Dispatchers.Default) { json.decodeFromString<List<T>>(txt) }
    }

    suspend fun contar(tabela: String, vararg q: Pair<String, String>): Long {
        val consulta = filtro18(tabela, q.toList()) + listOf("select" to "id", "limit" to "1")
        val (_, h) = pedir("GET", "/rest/v1/$tabela", consulta, extras = mapOf("Prefer" to "count=exact"))
        return h["Content-Range"]?.substringAfter('/')?.toLongOrNull() ?: 0L
    }

    suspend fun inserir(tabela: String, corpo: JsonElement, conflito: String? = null, retornar: Boolean = false): String {
        val prefer = buildList {
            if (conflito != null) add("resolution=merge-duplicates")
            add(if (retornar) "return=representation" else "return=minimal")
        }.joinToString(",")
        val consulta = if (conflito != null) listOf("on_conflict" to conflito) else emptyList()
        return pedir("POST", "/rest/v1/$tabela", consulta, corpo.toString(), mapOf("Prefer" to prefer)).first
    }

    suspend fun atualizar(tabela: String, corpo: JsonElement, vararg filtro: Pair<String, String>) {
        pedir("PATCH", "/rest/v1/$tabela", filtro.toList(), corpo.toString(), mapOf("Prefer" to "return=minimal"))
    }

    suspend fun apagar(tabela: String, vararg filtro: Pair<String, String>) {
        pedir("DELETE", "/rest/v1/$tabela", filtro.toList())
    }

    suspend fun rpc(nome: String, corpo: JsonObject) {
        pedir("POST", "/rest/v1/rpc/$nome", corpo = corpo.toString())
    }

    /** Função do banco que devolve linhas de uma tabela (dá para pedir colunas e relações com "select"). */
    suspend inline fun <reified T> rpcLista(nome: String, corpo: JsonObject, vararg q: Pair<String, String>): List<T> =
        json.decodeFromString<List<T>>(pedir("POST", "/rest/v1/rpc/$nome", filtro18(nome, q.toList()), corpo.toString()).first)

    /** Chama uma função do banco e devolve a resposta (JSON) como texto. */
    suspend fun rpcTexto(nome: String, corpo: JsonObject): String =
        pedir("POST", "/rest/v1/rpc/$nome", corpo = corpo.toString()).first

    // ---------- login ----------
    private fun guardarResposta(txt: String): Boolean {
        val o = json.parseToJsonElement(txt).jsonObject
        val at = o["access_token"]?.jsonPrimitive?.contentOrNull ?: return false
        val rt = o["refresh_token"]?.jsonPrimitive?.contentOrNull ?: return false
        val usuario = o["user"]?.jsonObject
        guardar(
            Sessao(
                access_token = at,
                refresh_token = rt,
                expires_at = agora() + (o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L),
                user_id = usuario?.get("id")?.jsonPrimitive?.contentOrNull ?: "",
                email = usuario?.get("email")?.jsonPrimitive?.contentOrNull,
            )
        )
        return true
    }

    private suspend fun renovar(refresh: String) {
        val corpo = buildJsonObject { put("refresh_token", refresh) }.toString()
        guardarResposta(pedir("POST", "/auth/v1/token", listOf("grant_type" to "refresh_token"), corpo, comLogin = false).first)
    }

    suspend fun entrar(email: String, senha: String) {
        val corpo = buildJsonObject { put("email", email); put("password", senha) }.toString()
        if (!guardarResposta(pedir("POST", "/auth/v1/token", listOf("grant_type" to "password"), corpo, comLogin = false).first)) {
            throw IOException("Não foi possível entrar")
        }
    }

    /** Devolve true se a conta já ficou logada (sem precisar confirmar e-mail). */
    suspend fun criarConta(email: String, senha: String, nome: String): Boolean {
        // a conta é criada já confirmada pelo banco (sem link de e-mail) e o app entra em seguida
        val corpo = buildJsonObject { put("p_email", email); put("p_senha", senha); put("p_nome", nome) }.toString()
        pedir("POST", "/rest/v1/rpc/criar_conta", corpo = corpo, comLogin = false)
        entrar(email, senha)
        return true
    }

    suspend fun recuperarSenha(email: String) {
        pedir("POST", "/auth/v1/recover", corpo = buildJsonObject { put("email", email) }.toString(), comLogin = false)
    }

    fun sair() = guardar(null)
}
