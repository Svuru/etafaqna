package com.egycloud.secureid

import com.egycloud.secureid.passkey.HttpPasskeyRpClient
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ServerContractJoinTest {
    @Test
    fun `join sends invite in authenticated POST and returns server result`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var method = ""
        var authorization = ""
        var body = ""
        server.createContext("/v1/contracts/join") { exchange ->
            method = exchange.requestMethod
            authorization = exchange.requestHeaders.getFirst("Authorization") ?: ""
            body = exchange.requestBody.bufferedReader().use { it.readText() }
            val response = "{\"contractId\":\"contract-1\",\"alreadyMember\":true}".toByteArray()
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val client = HttpPasskeyRpClient("http://127.0.0.1:${server.address.port}")
            val result = client.joinContractByInvite("test-token", "ABCDEFGHJKLMNPQRSTUVWXYZ").getOrThrow()
            assertEquals("POST", method)
            assertEquals("Bearer test-token", authorization)
            assertEquals("ABCDEFGHJKLMNPQRSTUVWXYZ", JSONObject(body).getString("inviteCode"))
            assertEquals("contract-1", result.contractId)
            assertTrue(result.alreadyMember)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `uncertain commit is returned as failure without replaying the join`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val calls = AtomicInteger()
        server.createContext("/v1/contracts/join") { exchange ->
            calls.incrementAndGet()
            val response = "{\"error\":\"COMMIT_OUTCOME_UNCERTAIN\",\"uncertainCommit\":true}".toByteArray()
            exchange.sendResponseHeaders(504, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val client = HttpPasskeyRpClient("http://127.0.0.1:${server.address.port}")
            val result = client.joinContractByInvite("test-token", "ABCDEFGHJKLMNPQRSTUVWXYZ")
            assertTrue(result.isFailure)
            assertEquals(1, calls.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `unavailable invite does not disclose whether code or recipient was wrong`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/contracts/join") { exchange ->
            val response = "{\"error\":\"INVITE_INVALID_OR_UNAVAILABLE\"}".toByteArray()
            exchange.sendResponseHeaders(404, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val client = HttpPasskeyRpClient("http://127.0.0.1:${server.address.port}")
            val error = client.joinContractByInvite("test-token", "ABCDEFGHJKLMNPQRSTUVWXYZ")
                .exceptionOrNull()
            assertTrue(error != null)
            assertTrue(error!!.message!!.contains("تعذر استخدام الدعوة"))
            assertTrue(error.message!!.contains("موثقًا"))
        } finally {
            server.stop(0)
        }
    }
}
