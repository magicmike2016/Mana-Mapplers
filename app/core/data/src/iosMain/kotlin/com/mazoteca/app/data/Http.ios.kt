package com.mazoteca.app.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout

actual fun httpClient(): HttpClient = HttpClient(Darwin) { install(HttpTimeout) { requestTimeoutMillis = 30_000; connectTimeoutMillis = 15_000 } }
