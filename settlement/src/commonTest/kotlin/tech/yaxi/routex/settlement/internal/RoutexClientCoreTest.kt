package tech.yaxi.routex.settlement.internal

import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tech.yaxi.routex.models.InternalRoutexApi
import tech.yaxi.routex.settlement.ChaChaBox
import tech.yaxi.routex.settlement.ChaChaBoxKeys
import tech.yaxi.routex.settlement.ReportVerifierTest
import tech.yaxi.routex.settlement.Settlement
import tech.yaxi.routex.tickets.RoutexTicketIssuer
import tech.yaxi.routex.transport.HttpRequest
import tech.yaxi.routex.transport.HttpResponse
import tech.yaxi.routex.transport.HttpTransport

@OptIn(InternalRoutexApi::class)
class RoutexClientCoreTest {
    @Test
    fun remembersTheTicketsInvocationTraceId() =
        runTest {
            // The recorded settlement uses V2 keys.
            if (!mlKem768IsAvailable()) return@runTest
            val core =
                RoutexClientCore {
                    Settlement(Url("https://routex.test"), Routex(), SIGNING_KEYS, clientKeys = CLIENT_KEYS)
                }

            val ticket = RoutexTicketIssuer("key", ByteArray(32)).accounts()

            core.request(ticket, "info", null)
            assertNull(core.invocationTraceId(ticket))

            // Later requests do not replace the invocation trace ID.
            core.request(ticket, "accounts", null)
            core.request(ticket, "info", null)
            assertContentEquals(INVOCATION_TRACE_ID, core.invocationTraceId(ticket)?.bytes)
            assertContentEquals(REQUEST_TRACE_ID, core.traceId?.bytes)
        }

    /** Answers key settlements with the recorded settlement and other requests with a trace ID. */
    private class Routex : HttpTransport {
        override suspend fun execute(request: HttpRequest): HttpResponse {
            val path = request.url.encodedPath
            if (path == "/key-settlement") return HttpResponse(200, headersOf(), SETTLEMENT)
            val traceId = if (path == "/accounts") INVOCATION_TRACE_ID else REQUEST_TRACE_ID
            return HttpResponse(
                200,
                headersOf("yaxi-trace-id", Base64.encode(ChaChaBox.seal(CLIENT_KEYS.publicKey, traceId))),
                ChaChaBox.seal(CLIENT_KEYS.publicKey, ByteArray(0)),
            )
        }
    }

    private companion object {
        val INVOCATION_TRACE_ID = ByteArray(33) { 'i'.code.toByte() }
        val REQUEST_TRACE_ID = ByteArray(33) { 't'.code.toByte() }

        // A key settlement recorded in an SEV-SNP guest; a test key signs its system version.
        val CLIENT_KEYS =
            keys(
                "zRHWSF1bWnLjDELVCOaIJi//LZHTRzFchgh5jyC9EqGqfmheuosz8P3YT6JgktfxWw3xdbdmuYFo" +
                    "8AG9jxhQ+6hFEcBSOr4rwYxtoJy91PBedsoREqDvzYnZ97TRLJpt",
            )
        val SIGNING_KEYS =
            mapOf(
                "dYa685dhHap8RSUtB4DDy1l4UcycsGhklBnV5a/4HSg=" to
                    Base64.decode("qzLgDnRegbiQzY416i9/MClrmMp24jcHzaWCWSWSutA="),
            )
        const val SYSTEM_VERSION: String =
            """
            {
              "kind": "release",
              "generation": 1,
              "createdAt": "2026-11-26T14:01:58.872068015+00:00",
              "ref": "",
              "launchMeasurement": "+7+vfLyQ79/AO0/m72l9Yeyq/17LpqO4fx8FAADRWDRYwksUXOdVNI6orKM5QxCx",
              "signature": {
                "keyId": "dYa685dhHap8RSUtB4DDy1l4UcycsGhklBnV5a/4HSg=",
                "value": "+jDUXgbfAXVnD2g271ECuCseIBaLbSbGHxqKOMnw26QcTQzRc+CpJ/zmw4+W78L2zkWzAaAWcyMYBxdmLwodAQ=="
              }
            }
            """
        const val CHACHA_BOX: String =
            "An4a14xNho4b6pg4CsN7QpK5XyufnEn70ZBTHuvRlJZQpP2iA3BLlVFxt+DxZ8/i6m441KKe2m3xytRaqxkdu/fzdDhYq9eX" +
                "jJoIgzLyB6ZIXqiOhvuVMUrMHpr5KoVtHOkF8NTSRf8xtu8GxdsW3+p9cOxS3pncs2chM8rZjyFZ6ZZ5qs+7p96IvGByJEcn" +
                "hz1vZkbEQA2p1HS0ujjsuilY2jWWQlE83exydGZquvPtCC7x/Pyjh323db3XkPFAMnuPHEW41jaay1hgQqjQGoVRtObr3Ow3" +
                "khxSq/zOf3Qch757MlUw31y0oBBkaijtKS2mLGWSJrHULWnXmrqs1bDaHLFp2SgW4MqHsWTjKpkB3c6nBV6IkWj15CQ10Xul" +
                "gJ6oFNAdFX5VrKR9XabzVfum3NnO+ZVewbcpD22M/hSQDQKrxMpKn9jY52pS2BLo1ZQMJhTrWqH7qHep4+ccPzsThEM3rmV0" +
                "RWR2U69MuKdgi5k+GK3ErRqVYX07WUaTjmp1WMcYIm6Hed26ZeyLs4NeTRfzQorkZ1kqIlMwcl9juE2zFZkhtNnMwNiCNFCB" +
                "boWhiJhYSFzgr4q86o1pSLwWnW429H2kp1ACrd7d+IjZ0fwJ0fvcdToopMNSIPXh7NzgNmedWlCvOJRytN2htC1isNFJq9Pu" +
                "HVzL30hEAlSZwXxLkXEhE+MyQoGbnTGgx68SlHeSuBehKtFWfMgRzNKTlV6xDv0KXdkVUZaPjmJrVi9K2j33Tu98JH0qoxlA" +
                "oHZ0gLQVIbQNGAWucnGRWnmpPXMR6OVUIMHuJgjjWfJ+5uBQMcTdF048gJFGCQV6n+A5MZpjU7MrqTmlvtQda3sLd4ifmZls" +
                "qNpIfJU2Mj9ukybMNM/rLx37qW2EVRHr9uLCQySXjP5UNE84MqfXEE9WUwMWM8frONeAI3koUprudzsyMgafJpbv6ajz7U/W" +
                "EYIm8l1bboamp/PSXoF1O7wyXOLCOCFqi248dmb1n7XR6XpSUNghQ0EfWzY+0aHn7tJU3EEYfscrzD+dBQM85WJuo7kxTKg9" +
                "Fn+eta1JI9EQmnOgGgk8IZ1EAZDWX6pk6+nZCtYlJ26M9Xw5ebTGX9z85JA2WWnaegNbnydQc1dxjM8mISv+U2Y8SxN9DBPj" +
                "zQ4iimd30Nfj8AalAhR18TPnsTZ8BkF5TyF3wrM3df5buV8TBZUuLpLm9uOeusIY6lQDawDC4iC4K+3ij4cEG1ieHtljvfOi" +
                "ce375hLoQx8KdXcDcGUfGBunsw68gS0O20CTlOTZjIy/sJNlREmze9DsIfmvtejwneb74KCb3C+BZMgFI/UQRjm2B48GMbN/" +
                "rXa9nzr1gNbP2fKv2ubbpWcDjlOTmUhDAyGfE1q4EV6RYAP4JLEcEB8H8CE7L3mOliho2fL+Wx0AcA1N4pocMsGO75ULcfUQ" +
                "8pQgERNtl2HQtHUiwNDkkuphSTYe4EFGqs0fOc5U+ysl88cvzd9phGiDdkTz0SidpgkG1svPSMVBcsNBYmgGShYbk33jBwEr" +
                "wCHBXTIixBTTZtsjsNkfM+XkLw11HKtCWyUaNX/OHBrGUrpZeFb4b2YuUxE55lcC8K5+NfdHCCApREv3Bnh/XhroFal2l5yX" +
                "TPQynwuCYLWSgHqdvgDsia5/0qrLSuRYCJ7UFbNb8HH1eQN9scDqj7CdLFKFBTGrGb5FfqIdZDGkG1+orOEpPAyabAveTW7L" +
                "oHRmZURAZ7o2PsEjxdmimE1O9s5AKGoVop+ttQj/Vq4IBQLVPucb8rgZMDPI86iJxXjzI8ZHNuK5VnVJjpucxLyOHu2rjdKV" +
                "TmCIBp6+G6LNLqgk9Pwqkxf4wp8kfeWmEZSU6AArvvWFLZn79Ble2EzFuZvdeudLS34PG+9MBAIYWZz7vUlcTdQIO8pyOMIk" +
                "K3foY3VU8ijgdzIvZw8l93lmAsrZL4twKTsvaScsVsHuyPXjR90V+YsAuF6pJR+THyELAvbHKoZDhHuuqY5BSl01L3Fdu0sv" +
                "LTvYvX6ZPuYhLDENDMVh7cIADyMRLimmZlO0lRw9Ya5xZD1XqFa0aNcNmL6hFpQSPk09I1+jA9e7YmWOrVUj06m/eXjhhind" +
                "mMqk312rJYaBKLRD5wxLOH1qZZwJf7WBi3BMLIHYjY08TvAtKp4hYgyrAgxPJFuYBrQa18OwOoXLWsbOFb3vk8746DVKue2m" +
                "rThGJ2HDLMti/KZAXA2SOPVdzDnRFsVDUhsCCyHOKE7kQp58Gin9DrSwAVrA2IvLBsB5FkrYBKYTd+wmWCma4vwrpSivIw0X" +
                "3OLag7pSXsuYGGAYmViQBQ9sDwrOrbXbhQPtZTtJguyI90ztZm2ats7Bz77sA4OSXWTXMjWhq6OJQkbSKzCDb6bVKqyCkcJz" +
                "o4BmeWVO2s2JS2iH+fWsPCiFftzaSfceNQy1wPs2gkn++dhgopJl6b3AZf/9D6HgvPPltsWoi0YD+UeNzb2LDisRQ9p2uJaM" +
                "br9NWEK4VNYT8SxxmstiesQai1kJ71xPS7arySlVzs6r0qk2ExfVdlpHYsjsTB/HRWhXuBJc+sSndNNxDEuIoOn0AZKmTQ3a" +
                "FqeJIrmNuTA/8AV0NnUCM0UdOj2LuBfWpU4rp4Eoqv1Mcp2/L7jBAHHhd7OSNs56Iv9iIFO01xLpoK/ub/1yU7S4qp1ac4j7" +
                "wnocCkVWs9RCquEMpcBKUk9v16vkGhAHY92/90HDecweoQm2LvXb/+Rj0eaafnNA4laNMLG8pscVDrQIZrvzOdY932KS4ync" +
                "qYk60HaTTLkXtk36YLhqyHzd/zNfilpWNlypWqv7EDFOIOnSXr+fhyADm1zazrRzuJtSJQhqEFmY+Ujz2HZ61Hb1fTXq4AVe" +
                "Awos7DM9tp5Jq7SU/p85bu4yhEeyFHKfhJWw++d07ZSeQlhcaJJzNkez6XoHuBxT7gXioCA21y5/UIXz/BXhjAvuAK2DwRGu" +
                "HGBm+Ms4KziWxsS+95JDwdziHr5Ej/GjmeSTUSPHZG/zBmu6Gx8SY21iN96JFOAyPRUWNMzHBJR1mVdaxrv4b8hoiI9qhpQT" +
                "3wMbWHS2V5HFnAQmdouQ9cPpY9TjXQo/CFTch7yGm5tNRSt/5GlgwDZhy4zr+EbejJHxwl6FgPNgrxNMVZQGCxq8LoldMBaM" +
                "KVXxWlCl6qd6cMKeDxeCMvp80UvfG84KQg+RnkVMHOG4XD58UxxyYW7huAoh2O10kHEKMo6owU6EHvipnyzvbQiQXLnsR/al" +
                "+ch7L68iUhLKf4BGURwCeh+wKta3XfhfCB3YnYVc0u/AfopSYfjqjBN9g2NLKwJf0ECCkQB7oZZd/Pp7H86FJDX6/ctoRT+S" +
                "VNvcFjVcNE9CNw9rSCLnjawyLTI2KIdzqAMTlfUBoQjUIouWp7bCL0v/WB06y/p1WB9sEj8ZFou0P7hEgPPcbq8TBg2O/Kj+" +
                "hbNcGHBIM8XBMaJbeTPq9rhP8RFJI+rL7s/bT7vt9fX+rCOlnusxwlVfdK6LGVYl6j9vKd9pKqjZxYro/b4lf+MDdmwD+J4k" +
                "nCbKMfFNhMQsHCleG2dblxaGzP8K93QmYvH/SNafbMCh0nmuqnZg8ESUz0MdaAOCM4Ec99/osudisrqlRH0a1qriik0T5zS1" +
                "wcWAw+4TNtzQRH2bCkJ1h19uVsghaNMtpGpYBQr9x+z5L+MylbZH/XAFoyXqonIGT+Q1sSKKs35wV0mWGu0q9J33jgWleXoc" +
                "OyE61UtGvwyTE23g+S46YchD5jgV2Jc1+Eheqw=="
        val SETTLEMENT: ByteArray =
            buildJsonObject {
                put("attestationReport", ReportVerifierTest.GENOA_REPORT)
                put("vcek", ReportVerifierTest.GENOA_VCEK_CHAIN_RANDOM_SERIAL)
                put("chachaBox", CHACHA_BOX)
                put("systemVersion", Json.parseToJsonElement(SYSTEM_VERSION))
            }.toString().encodeToByteArray()

        /** Builds keys from the encoding `x25519_sk(32) || ml_kem_seed(64)`. */
        fun keys(secret: String): ChaChaBoxKeys.V2 {
            val bytes = Base64.decode(secret)
            val x25519Secret = bytes.copyOfRange(0, 32)
            val x25519Public = x25519SharedSecret(x25519Secret, ByteArray(32).also { it[0] = 9 })
            return ChaChaBoxKeys.V2(x25519Secret, x25519Public, bytes.copyOfRange(32, bytes.size))
        }
    }
}
