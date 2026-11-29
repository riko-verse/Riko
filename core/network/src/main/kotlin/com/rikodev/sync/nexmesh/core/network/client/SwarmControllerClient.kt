package com.rikodev.sync.nexmesh.core.network.client

import com.rikodev.sync.nexmesh.core.network.server.SwarmNodeServer
import com.rikodev.sync.nexmesh.core.protocol.model.NodeHealthPayload
import com.rikodev.sync.nexmesh.core.protocol.model.PairConfirmRequest
import com.rikodev.sync.nexmesh.core.protocol.model.PairConfirmResponse
import com.rikodev.sync.nexmesh.core.protocol.model.PairInitRequest
import com.rikodev.sync.nexmesh.core.protocol.model.PairInitResponse
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteCreateFileRequest
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteFileOpResponse
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteMkdirRequest
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteRenameRequest
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteTransferOpRequest
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultListResponse
import com.rikodev.sync.nexmesh.core.protocol.model.TransferInitRequest
import com.rikodev.sync.nexmesh.core.protocol.model.TransferStatusResponse
import com.rikodev.sync.nexmesh.core.protocol.model.TrustedReconnectRequest
import com.rikodev.sync.nexmesh.core.protocol.model.TrustedReconnectResponse
import com.rikodev.sync.nexmesh.core.protocol.session.ActiveSwarmSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.cio.endpoint
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.timeout
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readFully
import io.ktor.utils.io.readInt
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.ByteArrayOutputStream
import java.io.OutputStream

class SwarmControllerClient : Closeable {

    private val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 120_000
            socketTimeoutMillis = 30_000
        }
        engine {
            maxConnectionsCount = 8
            endpoint {
                maxConnectionsPerRoute = 4
                keepAliveTime = 15_000
            }
        }
    }

    private fun baseUrl(host: String, port: Int): String {
        val safeHost = if (host.contains(':') && !host.startsWith('[')) "[$host]" else host
        return "http://$safeHost:$port"
    }

    suspend fun fetchHealth(host: String, port: Int, timeoutMs: Long = 1_500L): NodeHealthPayload? {
        return runCatching {
            val response = httpClient.get("${baseUrl(host, port)}/v1/health") {
                timeout {
                    connectTimeoutMillis = timeoutMs
                    requestTimeoutMillis = timeoutMs
                    socketTimeoutMillis = timeoutMs
                }
            }
            if (response.status.isSuccess()) response.body<NodeHealthPayload>() else null
        }.getOrNull()
    }

    suspend fun initPairing(host: String, port: Int, request: PairInitRequest): PairInitResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/pair/init") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        check(response.status.isSuccess()) { "Pairing init failed (HTTP ${response.status.value})" }
        return response.body()
    }

    suspend fun confirmPairing(host: String, port: Int, request: PairConfirmRequest): PairConfirmResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/pair/confirm") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        return response.body()
    }

    suspend fun reconnectTrusted(host: String, port: Int, request: TrustedReconnectRequest): TrustedReconnectResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/pair/reconnect") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        return response.body()
    }

    suspend fun listRemoteVaultFiles(
        host: String,
        port: Int,
        sessionId: String,
        parentId: String? = null
    ): RemoteVaultListResponse {
        val response = httpClient.get("${baseUrl(host, port)}/v1/vault/files") {
            header("X-NexMesh-Session", sessionId)
            if (!parentId.isNullOrBlank()) parameter("parentId", parentId)
        }
        check(response.status.isSuccess()) { "Storage listing failed (HTTP ${response.status.value})" }
        return response.body()
    }

    suspend fun getRemoteFileMeta(
        host: String,
        port: Int,
        sessionId: String,
        fileId: String
    ): RemoteVaultFileItem? {
        return runCatching {
            val response = httpClient.get("${baseUrl(host, port)}/v1/vault/meta/$fileId") {
                header("X-NexMesh-Session", sessionId)
            }
            if (response.status.isSuccess()) response.body<RemoteVaultFileItem>() else null
        }.getOrNull()
    }

    /**
     * Live Random-Access E2EE Byte-Range Read used by NexMeshDocumentsProvider.
     * Streams ONLY the requested byte window directly from the Storage Phone — zero local copy!
     */
    suspend fun readRemoteByteRange(
        host: String,
        port: Int,
        session: ActiveSwarmSession,
        fileId: String,
        offset: Long,
        length: Int,
        seq: Int
    ): ByteArray {
        val safeLen = length.coerceIn(1, 256 * 1024)
        val response = httpClient.get("${baseUrl(host, port)}/v1/vault/range/$fileId") {
            header("X-NexMesh-Session", session.sessionId)
            parameter("offset", offset)
            parameter("length", safeLen)
            parameter("seq", seq)
        }
        check(response.status.isSuccess()) { "Remote stream read failed (HTTP ${response.status.value})" }
        val encrypted = response.readRawBytes()
        val aad = "range:$fileId:$offset:$seq".toByteArray(Charsets.UTF_8)
        return session.cipher.decryptFrame(
            ciphertextWithTag = encrypted,
            offset = 0,
            length = encrypted.size,
            chunkIndex = SwarmNodeServer.VAULT_RANGE_CHANNEL,
            frameSeq = seq,
            aad = aad
        )
    }


    suspend fun createRemoteFolder(
        host: String,
        port: Int,
        sessionId: String,
        parentId: String?,
        name: String
    ): RemoteFileOpResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/vault/mkdir") {
            header("X-NexMesh-Session", sessionId)
            contentType(ContentType.Application.Json)
            setBody(RemoteMkdirRequest(parentId = parentId, name = name))
        }
        return response.body()
    }

    suspend fun createRemoteFile(
        host: String,
        port: Int,
        sessionId: String,
        parentId: String?,
        name: String,
        mimeType: String = "text/plain"
    ): RemoteFileOpResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/vault/create-file") {
            header("X-NexMesh-Session", sessionId)
            contentType(ContentType.Application.Json)
            setBody(RemoteCreateFileRequest(parentId = parentId, name = name, mimeType = mimeType))
        }
        return response.body()
    }

    suspend fun writeRemoteFileBytes(
        host: String,
        port: Int,
        session: ActiveSwarmSession,
        fileId: String,
        bytes: ByteArray,
        seq: Int = (System.currentTimeMillis() and 0x7FFF).toInt().coerceAtLeast(1)
    ): RemoteFileOpResponse {
        val aad = "write:$fileId:$seq".toByteArray(Charsets.UTF_8)
        val encrypted = session.cipher.encryptFrame(
            plaintext = bytes,
            offset = 0,
            length = bytes.size,
            chunkIndex = SwarmNodeServer.VAULT_WRITE_CHANNEL,
            frameSeq = seq,
            aad = aad
        )
        val response = httpClient.put("${baseUrl(host, port)}/v1/vault/write/$fileId") {
            header("X-NexMesh-Session", session.sessionId)
            parameter("seq", seq)
            setBody(encrypted)
        }
        return response.body()
    }

    suspend fun renameRemoteEntry(
        host: String,
        port: Int,
        sessionId: String,
        fileId: String,
        newName: String
    ): RemoteFileOpResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/vault/rename") {
            header("X-NexMesh-Session", sessionId)
            contentType(ContentType.Application.Json)
            setBody(RemoteRenameRequest(fileId = fileId, newName = newName))
        }
        return response.body()
    }

    suspend fun deleteRemoteEntry(
        host: String,
        port: Int,
        sessionId: String,
        fileId: String
    ): RemoteFileOpResponse {
        val response = httpClient.delete("${baseUrl(host, port)}/v1/vault/delete/$fileId") {
            header("X-NexMesh-Session", sessionId)
        }
        return response.body()
    }

    suspend fun copyOrMoveRemoteEntry(
        host: String,
        port: Int,
        sessionId: String,
        sourceFileId: String,
        targetParentId: String,
        move: Boolean
    ): RemoteFileOpResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/vault/transfer-op") {
            header("X-NexMesh-Session", sessionId)
            contentType(ContentType.Application.Json)
            setBody(RemoteTransferOpRequest(sourceFileId, targetParentId, move))
        }
        return response.body()
    }

    suspend fun readRemoteFileBytes(
        host: String,
        port: Int,
        session: ActiveSwarmSession,
        fileId: String,
        totalSizeBytes: Long,
        maxBytes: Int = 4 * 1024 * 1024
    ): ByteArray {
        val targetLen = totalSizeBytes.coerceAtMost(maxBytes.toLong()).toInt().coerceAtLeast(0)
        if (targetLen == 0) return ByteArray(0)
        val out = ByteArrayOutputStream(targetLen)
        var offset = 0L
        var seq = 1
        while (offset < targetLen) {
            val want = minOf(256 * 1024, (targetLen - offset).toInt())
            val chunk = readRemoteByteRange(host, port, session, fileId, offset, want, seq++)
            if (chunk.isEmpty()) break
            out.write(chunk)
            offset += chunk.size
        }
        return out.toByteArray()
    }

    suspend fun downloadRemoteVaultFile(
        host: String,
        port: Int,
        session: ActiveSwarmSession,
        fileId: String,
        totalSizeBytes: Long,
        outputStream: OutputStream,
        onBytesDownloaded: (downloadedBytes: Long) -> Unit = {}
    ): Long {
        var totalWritten = 0L
        httpClient.prepareGet("${baseUrl(host, port)}/v1/vault/download/$fileId") {
            header("X-NexMesh-Session", session.sessionId)
            timeout {
                requestTimeoutMillis = 600_000L
                socketTimeoutMillis = 60_000L
            }
        }.execute { response ->
            check(response.status.isSuccess()) { "Stream failed (HTTP ${response.status.value})" }
            val channel = response.bodyAsChannel()
            outputStream.use { out ->
                var frameSeq = 0
                while (!channel.isClosedForRead) {
                    val frameLen = try {
                        channel.readInt()
                    } catch (_: Exception) {
                        break
                    }
                    if (frameLen == 0) break
                    val cipherBytes = ByteArray(frameLen)
                    channel.readFully(cipherBytes, 0, frameLen)
                    val aad = "vault:$fileId:$frameSeq".toByteArray(Charsets.UTF_8)
                    val plain = session.cipher.decryptFrame(
                        ciphertextWithTag = cipherBytes,
                        offset = 0,
                        length = frameLen,
                        chunkIndex = SwarmNodeServer.VAULT_DOWNLOAD_CHANNEL,
                        frameSeq = frameSeq,
                        aad = aad
                    )
                    out.write(plain)
                    totalWritten += plain.size
                    onBytesDownloaded(totalWritten)
                    frameSeq++
                }
                out.flush()
            }
        }
        return totalWritten
    }

    suspend fun initTransfer(
        host: String,
        port: Int,
        sessionId: String,
        request: TransferInitRequest
    ): TransferStatusResponse {
        val response = httpClient.post("${baseUrl(host, port)}/v1/transfer/init") {
            header("X-NexMesh-Session", sessionId)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        check(response.status.isSuccess()) { "Transfer init failed (HTTP ${response.status.value})" }
        return response.body()
    }

    suspend fun uploadEncryptedChunk(
        host: String,
        port: Int,
        sessionId: String,
        transferId: String,
        chunkIndex: Int,
        chunkSha256: String,
        lz4Compressed: Boolean,
        bodyContent: OutgoingContent.WriteChannelContent
    ): TransferStatusResponse {
        val response = httpClient.put("${baseUrl(host, port)}/v1/transfer/$transferId/chunk/$chunkIndex") {
            header("X-NexMesh-Session", sessionId)
            header("X-Chunk-Sha256", chunkSha256)
            header("X-NexMesh-Lz4", if (lz4Compressed) "1" else "0")
            setBody(bodyContent)
        }
        check(response.status.isSuccess()) { "Chunk #$chunkIndex upload failed (HTTP ${response.status.value})" }
        return response.body()
    }

    override fun close() {
        httpClient.close()
    }
}
