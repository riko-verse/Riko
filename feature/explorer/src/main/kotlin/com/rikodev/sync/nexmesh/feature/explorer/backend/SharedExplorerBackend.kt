package com.rikodev.sync.nexmesh.feature.explorer.backend

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.rikodev.sync.nexmesh.core.network.client.SwarmControllerClient
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteFileOpResponse
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultFileItem
import com.rikodev.sync.nexmesh.core.protocol.model.RemoteVaultListResponse
import com.rikodev.sync.nexmesh.core.protocol.session.ActiveSwarmSession
import com.rikodev.sync.nexmesh.core.vdfs.storage.SafVaultMountManager
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerFileClassifier
import com.rikodev.sync.nexmesh.feature.explorer.model.ExplorerSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Reusable Shared Storage Backend for :feature:explorer.
 * Routes operations cleanly between:
 * - REMOTE_STORAGE: Connected Storage Phone via existing NexMesh E2EE SwarmControllerClient
 * - LOCAL_SHARED: User-authorized SAF Shared Folders & Shared Files via SafVaultMountManager
 *
 * Zero whole-directory downloads; temporary viewer buffers are scoped to cacheDir and cleaned on exit.
 */
class SharedExplorerBackend(
    private val appContext: Context,
    private val safVaultMountManager: SafVaultMountManager,
    private val controllerClient: SwarmControllerClient,
    private val documentsAuthority: String,
    private val activeSessionProvider: () -> Triple<ActiveSwarmSession, String, Int>?
) {
    private val viewerCacheDir: File by lazy {
        File(appContext.cacheDir, "nexmesh_viewer_tmp").apply { mkdirs() }
    }

    fun isRemoteConnected(): Boolean = activeSessionProvider() != null

    suspend fun list(source: ExplorerSource, parentId: String?): Result<RemoteVaultListResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.listChildren(parentId)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: error("No Storage Phone connected. Connect a device in Devices first.")
                        controllerClient.listRemoteVaultFiles(host, port, session.sessionId, parentId)
                    }
                }
            }
        }

    suspend fun createFolder(source: ExplorerSource, parentId: String?, name: String): RemoteFileOpResponse =
        withContext(Dispatchers.IO) {
            runCatching {
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.createFolder(parentId, name)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                        controllerClient.createRemoteFolder(host, port, session.sessionId, parentId, name)
                    }
                }
            }.getOrElse { err -> RemoteFileOpResponse(false, "Create folder failed: ${err.message}") }
        }

    suspend fun createFile(source: ExplorerSource, parentId: String?, name: String): RemoteFileOpResponse =
        withContext(Dispatchers.IO) {
            runCatching {
                val mime = ExplorerFileClassifier.mimeForFileName(name)
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.createFile(parentId, name, mime)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                        controllerClient.createRemoteFile(host, port, session.sessionId, parentId, name, mime)
                    }
                }
            }.getOrElse { err -> RemoteFileOpResponse(false, "Create file failed: ${err.message}") }
        }

    suspend fun readBytes(
        source: ExplorerSource,
        item: RemoteVaultFileItem,
        maxBytes: Int = 2 * 1024 * 1024
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            when (source) {
                ExplorerSource.LOCAL_SHARED -> safVaultMountManager.readFileBytes(item.fileId, maxBytes).getOrThrow()
                ExplorerSource.REMOTE_STORAGE -> {
                    val (session, host, port) = activeSessionProvider()
                        ?: error("Storage Phone is offline")
                    controllerClient.readRemoteFileBytes(
                        host = host,
                        port = port,
                        session = session,
                        fileId = item.fileId,
                        totalSizeBytes = item.sizeBytes,
                        maxBytes = maxBytes
                    )
                }
            }
        }
    }

    suspend fun writeBytes(source: ExplorerSource, fileId: String, bytes: ByteArray): RemoteFileOpResponse =
        withContext(Dispatchers.IO) {
            runCatching {
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.writeFileBytes(fileId, bytes)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                        controllerClient.writeRemoteFileBytes(host, port, session, fileId, bytes)
                    }
                }
            }.getOrElse { err -> RemoteFileOpResponse(false, "Save failed: ${err.message}") }
        }

    suspend fun rename(source: ExplorerSource, fileId: String, newName: String): RemoteFileOpResponse =
        withContext(Dispatchers.IO) {
            runCatching {
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.renameEntry(fileId, newName)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                        controllerClient.renameRemoteEntry(host, port, session.sessionId, fileId, newName)
                    }
                }
            }.getOrElse { err -> RemoteFileOpResponse(false, "Rename failed: ${err.message}") }
        }

    suspend fun delete(source: ExplorerSource, fileId: String): RemoteFileOpResponse =
        withContext(Dispatchers.IO) {
            runCatching {
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> safVaultMountManager.deleteEntry(fileId)
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                        controllerClient.deleteRemoteEntry(host, port, session.sessionId, fileId)
                    }
                }
            }.getOrElse { err -> RemoteFileOpResponse(false, "Delete failed: ${err.message}") }
        }

    suspend fun copyOrMove(
        source: ExplorerSource,
        sourceFileId: String,
        targetParentId: String,
        move: Boolean
    ): RemoteFileOpResponse = withContext(Dispatchers.IO) {
        runCatching {
            when (source) {
                ExplorerSource.LOCAL_SHARED -> safVaultMountManager.copyOrMoveEntry(sourceFileId, targetParentId, move)
                ExplorerSource.REMOTE_STORAGE -> {
                    val (session, host, port) = activeSessionProvider()
                        ?: return@withContext RemoteFileOpResponse(false, "Storage Phone is offline")
                    controllerClient.copyOrMoveRemoteEntry(host, port, session.sessionId, sourceFileId, targetParentId, move)
                }
            }
        }.getOrElse { err -> RemoteFileOpResponse(false, "${if (move) "Move" else "Copy"} failed: ${err.message}") }
    }

    /**
     * Streams a single opened Image / Video / PDF into a temporary cache file for native Android viewers
     * (PdfRenderer / VideoView / BitmapFactory) and cleans up when closed. Never copies permanently.
     */
    suspend fun prepareTempViewerFile(source: ExplorerSource, item: RemoteVaultFileItem): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                viewerCacheDir.mkdirs()
                val safeName = item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(viewerCacheDir, "${System.currentTimeMillis()}_$safeName")
                when (source) {
                    ExplorerSource.LOCAL_SHARED -> {
                        val (_, input) = safVaultMountManager.openMountedFileInputStream(item.fileId)
                            ?: error("Could not read local shared file")
                        input.use { src ->
                            FileOutputStream(outFile).use { dst -> src.copyTo(dst, 64 * 1024) }
                        }
                    }
                    ExplorerSource.REMOTE_STORAGE -> {
                        val (session, host, port) = activeSessionProvider()
                            ?: error("Storage Phone is offline")
                        FileOutputStream(outFile).use { dst ->
                            controllerClient.downloadRemoteVaultFile(
                                host = host,
                                port = port,
                                session = session,
                                fileId = item.fileId,
                                totalSizeBytes = item.sizeBytes,
                                outputStream = dst
                            )
                        }
                    }
                }
                outFile
            }
        }

    fun clearViewerCache() {
        runCatching {
            viewerCacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    fun resolveContentUri(source: ExplorerSource, item: RemoteVaultFileItem): Uri? = when (source) {
        ExplorerSource.LOCAL_SHARED -> safVaultMountManager.resolveLocalUri(item.fileId)
        ExplorerSource.REMOTE_STORAGE -> DocumentsContract.buildDocumentUri(documentsAuthority, item.fileId)
    }
}
