package com.mazoteca.app.data

import io.ktor.client.HttpClient

/** Google de mentira para las pruebas. */
object FakeGoogle { var token: String? = "t"; var silent = true }
actual object GoogleAuth {
    actual suspend fun token(http: HttpClient, interactive: Boolean, email: String?): String? = if (interactive || FakeGoogle.silent) FakeGoogle.token else null
    actual suspend fun forget(token: String?) {}
    actual suspend fun signOut() {}
}
