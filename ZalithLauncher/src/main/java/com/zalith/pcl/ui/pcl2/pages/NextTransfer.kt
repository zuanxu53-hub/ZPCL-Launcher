package com.zalith.pcl.ui.pcl2.pages

import com.google.gson.JsonParser
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract as Docs
import com.zalith.pcl.game.version.installed.Version
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val NEXT_PACKAGE = "com.zpcl.next"
internal const val NEXT_AUTHORITY = "$NEXT_PACKAGE.files"
internal const val NEXT_VERSIONS = "zpcl/.minecraft/versions"

internal fun isNextTree(uri: Uri): Boolean = uri == Docs.buildTreeDocumentUri(NEXT_AUTHORITY, NEXT_VERSIONS)

/** 仅在 ZPCL 端运行。目标为 NEXT 临时授权的 DocumentsProvider。 */
internal class NextTransfer(private val resolver: ContentResolver, private val tree: Uri) {
    private val buffer = ByteArray(128 * 1024)
    private var added = 0
    private var worlds = 0
    private val renamed = mutableListOf<String>()
    private val errors = mutableListOf<String>()

    // NEXT 的外部版本只接受 ASCII ID，列表名称最多取前 40 位。
    private fun plan(versions: Uri, selected: List<Version>): Map<String, String> {
        val used = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        val children = Docs.buildChildDocumentsUriUsingTree(tree, Docs.getDocumentId(versions))
        checkNotNull(resolver.query(children, arrayOf(Docs.Document.COLUMN_DISPLAY_NAME), null, null, null)) {
            "无法读取 NEXT 版本目录"
        }.use { c -> while (c.moveToNext()) used.add(c.getString(0)) }
        val ids = selected.map { it.getVersionName() }
        val reserved = ids.toCollection(sortedSetOf(String.CASE_INSENSITIVE_ORDER))
        return ids.associateWith { id ->
            if (used.add(id)) return@associateWith id
            var n = 1
            var target: String
            do {
                val suffix = if (n == 1) "-migrated" else "-migrated-$n"
                target = id.take(40 - suffix.length) + suffix
                n++
            } while (target in reserved || !used.add(target))
            target
        }
    }

    private fun copyMetadata(file: File, stage: Uri, id: String, names: Map<String, String>) {
        check(!Files.isSymbolicLink(file.toPath())) { "不支持符号链接：${file.name}" }
        val json = file.reader().use { JsonParser.parseReader(it).asJsonObject }
        val dest = names.getValue(id)
        json.addProperty("id", dest)
        for (key in listOf("inheritsFrom", "jar")) {
            val ref = json.get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: continue
            names[ref]?.let { json.addProperty(key, it) }
        }
        val target = create(stage, "$dest.json", false)
        checkNotNull(resolver.openOutputStream(target, "w")).bufferedWriter().use { it.write(json.toString()) }
    }

    private fun create(parent: Uri, name: String, directory: Boolean): Uri {
        require(name.isNotEmpty() && name == name.trim() && name !in setOf(".", "..") &&
            '/' !in name && '\\' !in name) { "文件名不受支持：$name" }
        val type = if (directory) Docs.Document.MIME_TYPE_DIR else "application/octet-stream"
        val result = checkNotNull(Docs.createDocument(resolver, parent, type, name)) { "创建失败：$name" }
        check(Docs.getDocumentId(result).substringAfterLast('/') == name) { "目录中已有 $name" }
        return result
    }

    private suspend fun publish(parent: Uri, name: String, fill: suspend (Uri) -> Unit) {
        val temp = create(parent, ".zpcl-${UUID.randomUUID()}", true)
        try {
            fill(temp)
            currentCoroutineContext().ensureActive()
            checkNotNull(Docs.renameDocument(resolver, temp, name)) { "无法完成复制：$name" }
        } catch (e: Throwable) {
            runCatching { Docs.deleteDocument(resolver, temp) }
            throw e
        }
    }

    private fun entries(dir: File): Array<File> {
        check(!Files.isSymbolicLink(dir.toPath())) { "不支持符号链接：${dir.name}" }
        return checkNotNull(dir.listFiles()) { "无法读取 ${dir.name}" }
    }

    private suspend fun copy(source: File, parent: Uri, name: String = source.name) {
        currentCoroutineContext().ensureActive()
        check(!Files.isSymbolicLink(source.toPath())) { "不支持符号链接：${source.name}" }
        val target = create(parent, name, source.isDirectory)
        if (source.isDirectory) {
            for (item in entries(source)) copy(item, target)
        } else {
            check(source.isFile) { "无法读取 ${source.name}" }
            val size = source.length()
            var copied = 0L
            source.inputStream().use { input ->
                checkNotNull(resolver.openOutputStream(target, "w")).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        copied += n
                    }
                }
            }
            check(size == copied && size == source.length()) { "复制期间文件发生变化：${source.name}" }
        }
    }

    private suspend fun attempt(label: String, block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { errors += "$label · ${e.message ?: "复制失败"}" }
    }

    suspend fun run(selected: List<Version>, progress: suspend (String) -> Unit): String {
        require(isNextTree(tree))
        val versions = Docs.buildDocumentUriUsingTree(tree, NEXT_VERSIONS)
        val names = plan(versions, selected)
        for ((i, version) in selected.withIndex()) {
            val id = version.getVersionName()
            val dest = names.getValue(id)
            val display = if (dest == id) id else "$id（迁移） → $dest"
            val label = "${i + 1} / ${selected.size}  $display"
            progress(label)
            attempt(id) {
                require(Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,63}").matches(id) && ".." !in id && !id.endsWith('.')) {
                    "NEXT 不支持此版本名，请改用英文、数字、点、下划线、加减号（最多 64 位）"
                }
                val source = version.getVersionPath()
                val game = version.getGameDir()
                require(File(source, "$id.json").isFile) { "缺少版本 JSON" }
                var count = 0
                publish(versions, dest) { stage ->
                    val files = entries(source).filterNot {
                        it.name in setOf("saves", "logs", "crash-reports", "natives", ".cache")
                    }
                    for (file in files) when (file.name) {
                        "$id.json" -> copyMetadata(file, stage, id, names)
                        "$id.jar" -> copy(file, stage, "$dest.jar")
                        else -> copy(file, stage)
                    }
                    if (source.canonicalFile != game.canonicalFile) {
                        for (name in listOf("mods", "config", "resourcepacks", "shaderpacks", "options.txt")) {
                            val file = File(game, name)
                            if (file.exists() && files.none { it.name == name }) copy(file, stage)
                        }
                    }
                    val saves = File(game, "saves")
                    if (saves.isDirectory) {
                        val target = create(stage, "saves", true)
                        for (world in entries(saves).filter { it.isDirectory && File(it, "level.dat").isFile }) {
                            progress("$label · ${world.name}")
                            val folder = create(target, world.name, true)
                            for (file in entries(world)) if (file.name != "session.lock") copy(file, folder)
                            count++
                        }
                    }
                }
                added++
                worlds += count
                if (dest != id) renamed += display
            }
        }
        return buildString {
            append("新增 $added 个版本、$worlds 个存档。原文件已保留。")
            if (renamed.isNotEmpty()) append("\n同名另存 ${renamed.size} 个\n" + renamed.joinToString("\n"))
            if (errors.isNotEmpty()) append("\n失败 ${errors.size} 项\n" + errors.take(5).joinToString("\n"))
            append("\n打开最新版 NEXT 查看版本。存档位于对应版本目录，请开启版本隔离。首次启动可能需要联网补全依赖。")
        }
    }
}