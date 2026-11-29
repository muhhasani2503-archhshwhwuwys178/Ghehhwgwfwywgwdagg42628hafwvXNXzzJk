
package com.ivor.openstream.data.providers.lk21

import android.util.Base64
import android.util.Log
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

object HydraxProxy {
    var port: Int = 0

    @Volatile
    private var isRunning = false

    private var serverSocket: ServerSocket? = null

    private data class PartMap(
        val partSizes: List<Long>,
        val cumulativeStarts: List<Long>,
        val virtualTotalSize: Long
    )

    private val partMapCache = ConcurrentHashMap<String, PartMap>()

    private const val MAX_DISCOVERY_PARTS = 32

    private val proxyClient by lazy {
        OkHttpClient.Builder()
            .readTimeout(20, TimeUnit.SECONDS)
            .connectTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = 100
                    maxRequestsPerHost = 100
                }
            )
            .build()
    }

    fun sourceId(realUrl: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(realUrl.toByteArray(Charsets.UTF_8))
            .take(6)
            .joinToString("") { "%02x".format(it) }

    private fun physicalPartUrl(realUrl: String, partIndex: Int): String =
        if (partIndex == 0) realUrl else "$realUrl$partIndex"

    private fun discoverPartMap(
        realUrl: String,
        expectedVirtualSize: Long?,
        sourceId: String
    ): PartMap? {
        val sizes = mutableListOf<Long>()
        var total = 0L

        for (partIndex in 0 until MAX_DISCOVERY_PARTS) {
            val probe = Request.Builder()
                .url(physicalPartUrl(realUrl, partIndex))
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
                )
                .header("Referer", "https://abyssplayer.com/")
                .header("Origin", "https://abyssplayer.com")
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=0-0")
                .build()

            val partSize = try {
                proxyClient.newCall(probe).execute().use { probeResponse ->
                    if (probeResponse.code !in 200..299) {
                        if (
                            expectedVirtualSize == null &&
                            sizes.isNotEmpty() &&
                            probeResponse.code in setOf(404, 416)
                        ) {
                            null
                        } else {
                            Log.e(
                                "HydraxProxy",
                                "sourceMapFailed sourceId=$sourceId part=$partIndex " +
                                    "status=${probeResponse.code}"
                            )
                            return null
                        }
                    } else {
                        val physicalRange =
                            probeResponse.header("Content-Range").orEmpty()

                        Regex("(?i)^bytes\\s+\\d+-\\d+/(\\d+)$")
                            .find(physicalRange)
                            ?.groupValues
                            ?.getOrNull(1)
                            ?.toLongOrNull()
                            ?: if (probeResponse.code == 200) {
                                probeResponse.header("Content-Length")
                                    ?.toLongOrNull()
                            } else {
                                null
                            }
                    }
                }
            } catch (e: Exception) {
                Log.e(
                    "HydraxProxy",
                    "sourceMapFailed sourceId=$sourceId part=$partIndex " +
                        "error=${e.javaClass.simpleName}"
                )
                return null
            }

            if (partSize == null) {
                if (expectedVirtualSize == null && sizes.isNotEmpty()) {
                    break
                }

                Log.e(
                    "HydraxProxy",
                    "sourceMapFailed sourceId=$sourceId reason=part_size_missing"
                )
                return null
            }

            if (partSize <= 0L) {
                Log.e(
                    "HydraxProxy",
                    "sourceMapFailed sourceId=$sourceId reason=invalid_part_size"
                )
                return null
            }

            sizes.add(partSize)
            total += partSize

            if (expectedVirtualSize != null) {
                when {
                    total == expectedVirtualSize -> break

                    total > expectedVirtualSize -> {
                        Log.e(
                            "HydraxProxy",
                            "sourceMapFailed sourceId=$sourceId " +
                                "reason=parts_exceed_metadata sum=$total " +
                                "expected=$expectedVirtualSize"
                        )
                        return null
                    }
                }
            }
        }

        if (sizes.isEmpty()) return null

        if (expectedVirtualSize != null && total != expectedVirtualSize) {
            Log.e(
                "HydraxProxy",
                "sourceMapFailed sourceId=$sourceId " +
                    "reason=metadata_not_reached sum=$total " +
                    "expected=$expectedVirtualSize"
            )
            return null
        }

        val virtualTotal = expectedVirtualSize ?: total
        val starts = ArrayList<Long>(sizes.size)

        var cumulative = 0L

        sizes.forEach { size ->
            starts.add(cumulative)
            cumulative += size
        }

        val map = PartMap(
            sizes.toList(),
            starts,
            virtualTotal
        )

        Log.i(
            "HydraxProxy",
            "sourceMap sourceId=$sourceId " +
                "virtualTotal=${map.virtualTotalSize} " +
                "partCount=${map.partSizes.size} " +
                "partSizes=${map.partSizes}"
        )

        return map
    }

    private fun getPartMap(
        realUrl: String,
        expectedVirtualSize: Long?,
        sourceId: String
    ): PartMap? {
        partMapCache[realUrl]?.let {
            return it
        }

        return synchronized(partMapCache) {
            partMapCache[realUrl] ?: discoverPartMap(
                realUrl,
                expectedVirtualSize,
                sourceId
            )?.also {
                partMapCache[realUrl] = it
            }
        }
    }

    private fun writeRangeNotSatisfiable(
        output: java.io.OutputStream,
        virtualTotalSize: Long
    ) {
        output.write(
            "HTTP/1.1 416 Range Not Satisfiable\r\n".toByteArray()
        )
        output.write(
            "Content-Range: bytes */$virtualTotalSize\r\n".toByteArray()
        )
        output.write("Content-Length: 0\r\n".toByteArray())
        output.write("Connection: close\r\n\r\n".toByteArray())
        output.flush()
    }

    fun start() {
        Log.i(
            "HydraxProxy",
            "H3_DYNAMIC_MULTIPART_BUILD=20260901_H3_V1"
        )

        if (isRunning) return

        try {
            serverSocket = ServerSocket(
                0,
                50,
                java.net.InetAddress.getByName("127.0.0.1")
            )

            port = serverSocket!!.localPort
            isRunning = true

            thread {
                while (isRunning) {
                    try {
                        val client = serverSocket!!.accept()
                        thread {
                            handleClient(client)
                        }
                    } catch (e: Exception) {
                        if (isRunning) {
                            Log.w(
                                "HydraxProxy",
                                "Accept error: ${e.message}"
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(
                "HydraxProxy",
                "Gagal start server proxy: ${e.message}"
            )
        }
    }

    fun stop() {
        isRunning = false

        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }

        serverSocket = null
        port = 0

        Log.i(
            "HydraxProxy",
            "Proxy server dihentikan."
        )
    }

    private fun handleClient(client: Socket) {
        var response: Response? = null

        val clientId =
            System.currentTimeMillis().toString().takeLast(5)

        try {
            client.soTimeout = 15000

            val reader = BufferedReader(
                InputStreamReader(client.getInputStream())
            )

            val output = client.getOutputStream()

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")

            if (parts.size < 2) return

            val path = parts[1]

            if (!path.contains("?url=")) return

            val query = path.substringAfter("?")

            val params = query.split("&").associate { pair ->
                val eqIdx = pair.indexOf('=')

                if (eqIdx < 0) {
                    pair to ""
                } else {
                    pair.substring(0, eqIdx) to
                        pair.substring(eqIdx + 1)
                }
            }

            val encodedUrl = params["url"] ?: return
            val keyHex = params["key"] ?: return

            val realUrl = String(
                Base64.decode(encodedUrl, Base64.URL_SAFE)
            )

            val expectedVirtualSize =
                params["size"]
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }

            val sourceId =
                params["sid"]
                    ?.takeIf {
                        it.matches(Regex("[a-fA-F0-9]{12}"))
                    }
                    ?: HydraxProxy.sourceId(realUrl)

            var rangeHeader: String? = null

            while (true) {
                val line = reader.readLine()

                if (line.isNullOrEmpty()) break

                if (line.lowercase().startsWith("range:")) {
                    rangeHeader = line.substringAfter(":").trim()
                }
            }

            val requestedRange = rangeHeader
                ?.removePrefix("bytes=")
                ?.substringBefore(",")
                ?.split("-", limit = 2)

            val reqStart =
                requestedRange?.getOrNull(0)?.toLongOrNull() ?: 0L

            val reqEnd =
                requestedRange?.getOrNull(1)?.toLongOrNull()

            Log.i(
                "HydraxProxy",
                "[$clientId] [->] EXO MINTA RANGE : " +
                    (rangeHeader ?: "FULL (bytes=0-)")
            )

            val partMap = getPartMap(
                realUrl,
                expectedVirtualSize,
                sourceId
            )

            if (partMap == null) {
                Log.e(
                    "HydraxProxy",
                    "[$clientId] sourceMapUnavailable sourceId=$sourceId"
                )

                output.write(
                    "HTTP/1.1 503 Service Unavailable\r\n".toByteArray()
                )
                output.write(
                    "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        .toByteArray()
                )
                output.flush()

                return
            }

            if (
                reqStart < 0L ||
                reqStart >= partMap.virtualTotalSize ||
                (reqEnd != null && reqEnd < reqStart)
            ) {
                Log.w(
                    "HydraxProxy",
                    "[$clientId] invalidGlobalRange sourceId=$sourceId " +
                        "globalStart=$reqStart " +
                        "virtualTotal=${partMap.virtualTotalSize}"
                )

                writeRangeNotSatisfiable(
                    output,
                    partMap.virtualTotalSize
                )

                return
            }

            val partIndex =
                partMap.cumulativeStarts.indices.firstOrNull { index ->
                    val start = partMap.cumulativeStarts[index]

                    reqStart >= start &&
                        reqStart < start + partMap.partSizes[index]
                }

            if (partIndex == null) {
                Log.e(
                    "HydraxProxy",
                    "[$clientId] sourceMapGap " +
                        "sourceId=$sourceId globalStart=$reqStart"
                )

                writeRangeNotSatisfiable(
                    output,
                    partMap.virtualTotalSize
                )

                return
            }

            val partStart =
                partMap.cumulativeStarts[partIndex]

            val partSize =
                partMap.partSizes[partIndex]

            val localOffset =
                reqStart - partStart

            val requestedLocalEnd =
                reqEnd?.minus(partStart)

            val localEnd = minOf(
                partSize - 1L,
                requestedLocalEnd ?: (partSize - 1L)
            )

            val targetUrl =
                physicalPartUrl(realUrl, partIndex)

            val serverRangeHeader =
                "bytes=$localOffset-$localEnd"

            Log.i(
                "HydraxProxy",
                "[$clientId] H3_MAP globalStart=$reqStart " +
                    "sourceId=$sourceId mappedPart=$partIndex " +
                    "partStart=$partStart localOffset=$localOffset " +
                    "virtualTotal=${partMap.virtualTotalSize}"
            )

            val request = Request.Builder()
                .url(targetUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
                )
                .header("Referer", "https://abyssplayer.com/")
                .header("Origin", "https://abyssplayer.com")
                .header("Accept-Encoding", "identity")
                .header("Range", serverRangeHeader)
                .build()

            val startTime = System.currentTimeMillis()

            Log.d(
                "HydraxProxy",
                "[$clientId] upstreamRequest " +
                    "sourceId=$sourceId physicalRange=$serverRangeHeader"
            )

            response = proxyClient.newCall(request).execute()

            val timeTaken =
                System.currentTimeMillis() - startTime

            val code = response.code

            val contentRange =
                response.header("Content-Range") ?: "Kosong"

            val contentLength =
                response.header("Content-Length") ?: "Kosong"

            var translatedContentRange: String? = null

            if (code == 206 && contentRange != "Kosong") {
                try {
                    val match = Regex(
                        "(?i)^bytes\\s+(\\d+)-(\\d+)/(\\d+)$"
                    ).find(contentRange)

                    val physicalStart =
                        match?.groupValues?.getOrNull(1)?.toLongOrNull()

                    val physicalEnd =
                        match?.groupValues?.getOrNull(2)?.toLongOrNull()

                    if (
                        physicalStart != null &&
                        physicalEnd != null
                    ) {
                        val globalStart =
                            partStart + physicalStart

                        val globalEnd =
                            partStart + physicalEnd

                        translatedContentRange =
                            "bytes $globalStart-$globalEnd/" +
                                partMap.virtualTotalSize
                    }
                } catch (e: Exception) {
                    Log.w(
                        "HydraxProxy",
                        "[$clientId] contentRangeTranslateFailed: ${e.message}"
                    )
                }
            }

            Log.i(
                "HydraxProxy",
                "[$clientId] upstreamStatus=$code " +
                    "sourceId=$sourceId physicalRange=$contentRange " +
                    "virtualRange=${translatedContentRange ?: "NONE"} " +
                    "virtualTotal=${partMap.virtualTotalSize} " +
                    "timeMs=$timeTaken contentLength=$contentLength"
            )

            if (!response.isSuccessful) {
                output.write(
                    "HTTP/1.1 $code ${response.message}\r\n".toByteArray()
                )
                output.write(
                    "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        .toByteArray()
                )
                output.flush()

                Log.w(
                    "HydraxProxy",
                    "[$clientId] [!] Hydrax Error $code. " +
                        "Memutus body stream."
                )
                return
            }

            val responseBody = response.body ?: run {
                Log.e(
                    "HydraxProxy",
                    "[$clientId] Response body kosong."
                )
                output.write(
                    "HTTP/1.1 502 Bad Gateway\r\n".toByteArray()
                )
                output.write(
                    "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        .toByteArray()
                )
                output.flush()
                return
            }

            output.write(
                "HTTP/1.1 $code ${response.message}\r\n".toByteArray()
            )

            for ((key, value) in response.headers) {
                if (
                    key.equals("transfer-encoding", true) ||
                    key.equals("content-encoding", true) ||
                    key.equals("connection", true) ||
                    key.equals("content-range", true)
                ) {
                    continue
                }

                output.write(
                    "$key: $value\r\n".toByteArray()
                )
            }

            if (
                code == 206 &&
                translatedContentRange != null
            ) {
                output.write(
                    "Content-Range: $translatedContentRange\r\n"
                        .toByteArray()
                )
            }

            output.write(
                "Connection: close\r\n\r\n".toByteArray()
            )

            output.flush()

            val inputStream = responseBody.byteStream()

            val keyBytes =
                keyHex.toByteArray(Charsets.UTF_8)

            val secretKey =
                SecretKeySpec(keyBytes, "AES")

            val ivSpec =
                IvParameterSpec(keyBytes.copyOfRange(0, 16))

            val cipher =
                Cipher.getInstance("AES/CTR/NoPadding")

            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey,
                ivSpec
            )

            if (reqStart > 0 && reqStart < 65536) {
                cipher.update(
                    ByteArray(reqStart.toInt())
                )

                Log.d(
                    "HydraxProxy",
                    "[$clientId] [+] Cipher dimajukan sebanyak $reqStart byte"
                )
            } else if (reqStart >= 65536) {
                Log.d(
                    "HydraxProxy",
                    "[$clientId] [+] Bypass dekripsi karena offset >= 64KB ($reqStart)"
                )
            }

            var offset = reqStart
            var totalSent = 0L

            val buffer = ByteArray(32768)

            var bytesRead: Int

            while (
                inputStream.read(buffer).also {
                    bytesRead = it
                } != -1
            ) {
                if (offset < 65536) {
                    val n = minOf(
                        bytesRead.toLong(),
                        65536L - offset
                    ).toInt()

                    val decrypted =
                        cipher.update(buffer, 0, n)

                    if (decrypted != null) {
                        output.write(decrypted)
                    }

                    if (n < bytesRead) {
                        output.write(
                            buffer,
                            n,
                            bytesRead - n
                        )
                    }
                } else {
                    output.write(buffer, 0, bytesRead)
                }

                offset += bytesRead
                totalSent += bytesRead

                output.flush()
            }

            val finalTime =
                (
                    System.currentTimeMillis() -
                        startTime -
                        timeTaken
                    ) / 1000.0

            val kbps =
                if (finalTime > 0) {
                    (totalSent / 1024.0) / finalTime
                } else {
                    0.0
                }

            Log.i(
                "HydraxProxy",
                "[$clientId] [OK] Streaming Selesai. " +
                    "Total: $totalSent bytes | " +
                    "Speed: ${String.format("%.2f", kbps)} KB/s"
            )

        } catch (e: SocketException) {
            Log.w(
                "HydraxProxy",
                "[$clientId] [X] ExoPlayer memutus koneksi/Seek/Cancel: " +
                    (e.message ?: "Broken Pipe/Connection Reset")
            )
        } catch (e: Exception) {
            Log.e(
                "HydraxProxy",
                "[$clientId] [!] Error Stream putus di tengah jalan: ${e.message}"
            )
        } finally {
            try {
                response?.close()
            } catch (_: Exception) {
            }

            try {
                client.close()
            } catch (_: Exception) {
            }

            Log.d(
                "HydraxProxy",
                "[$clientId] [-] Socket ditutup & Memori dibersihkan."
            )
        }
    }
}
