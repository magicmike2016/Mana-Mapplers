package com.mazoteca.app

import com.mazoteca.app.data.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import kotlin.test.*

/** Usa el motor de red real de Android (OkHttp), que valida cada petición; solo la respuesta es de mentira. */
class OkHttpTest {
    private val seen = mutableListOf<String>()
    private val http = HttpClient(OkHttp) { engine { addInterceptor { c ->
        val r = c.request(); seen += r.url.host + " " + r.header("User-Agent"); val u = r.url.toString()
        val b = when { "collection" in u || "search" in u -> """{"data":[{"name":"Sol Ring"}]}"""; "autocomplete" in u -> """{"data":["Sol Ring"]}"""; "named" in u || "/cards/" in u -> """{"name":"Sol Ring"}"""; "about" in u -> """{"user":{"permissionId":"1","emailAddress":"a@b.c"}}"""; "drive/v3/files" in u && "upload" !in u -> """{"files":[]}"""; "commander_list" in u || "top_comm" in u -> "[]"; else -> "{}" }
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(b.toResponseBody("application/json".toMediaType())).build()
    } } }

    @Test fun everyServiceAcceptsTheRequests() = runBlocking {
        DesktopDir.dir = File(System.getProperty("java.io.tmpdir"), "mazo-ok-" + System.nanoTime()).apply { mkdirs() }
        val sf = Scryfall(http)
        assertEquals("Sol Ring", sf.named("Sol Ring")?.name); assertEquals("Sol Ring", sf.print("lea", "1★")?.name); assertEquals(1, sf.search("lang:es \"Anillo solar ñ\"")!!.data.size); assertEquals(listOf("Sol Ring"), sf.autocomplete("Lim-Dûl"))
        val o = Oracle(http, sf); o.load(listOf("Sol Ring")); assertNotNull(o.info["sol ring"]); o.commanders(); o.top(listOf("sol ring")); o.status(); o.combos(Deck("a", "A", cards = listOf(DeckCard("Sol Ring"))))
        val d = Drive(http, "tok"); assertEquals("1", d.who().first); assertNull(d.find()); d.write(null, "{\"n\":\"ñ\"}", "r1")
        assertTrue(seen.all { it.all { c -> c.code < 128 } }, "$seen")
    }
}
