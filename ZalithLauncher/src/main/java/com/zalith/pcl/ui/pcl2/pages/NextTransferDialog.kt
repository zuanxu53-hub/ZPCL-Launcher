package com.zalith.pcl.ui.pcl2.pages

import android.content.Intent
import android.net.Uri
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zalith.pcl.ui.pcl2.components.*
import com.zalith.pcl.ui.pcl2.data.LocalPclRuntime
import kotlinx.coroutines.*

private fun android.content.pm.PackageManager.matchesSigner(pkg: String, fingerprint: String): Boolean =
    runCatching {
        val digest = fingerprint.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        androidx.core.content.pm.PackageInfoCompat.hasSignatures(
            this, pkg, mapOf(digest to android.content.pm.PackageManager.CERT_INPUT_SHA256), true
        )
    }.getOrDefault(false)

@Composable
internal fun NextTransferDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val versions by LocalPclRuntime.current.versions.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val available = remember {
        context.packageManager.resolveContentProvider(NEXT_AUTHORITY, 0)?.packageName == NEXT_PACKAGE &&
            context.packageManager.matchesSigner(NEXT_PACKAGE, "cc1db4ab72c6e5760f3b79183e93a9b1621d44c59c4228db146002bc22c79b92")
    }
    var chosen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var result by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    fun start(tree: Uri) {
        val batch = versions.filter { it.getVersionName() in chosen }
        if (batch.isEmpty() || batch.size != chosen.size) {
            result = "版本列表有变化，请重新选择。"
            return
        }
        progress = "准备复制…"
        job = scope.launch {
            try {
                result = withContext(Dispatchers.IO) {
                    NextTransfer(resolver, tree).run(batch) { label ->
                        withContext(Dispatchers.Main) { progress = label }
                    }
                }
            } catch (_: CancellationException) {
                result = "已停止。已完成的版本和存档仍保留在 NEXT。"
            } catch (e: Exception) {
                result = "迁移未完成。${e.message ?: "请检查 NEXT 目录授权和可用空间。"}"
            } finally { progress = null }
        }
    }

    val grant = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        val uri = reply.data?.data
        if (reply.resultCode == Activity.RESULT_OK && uri != null && isNextTree(uri)) {
            start(uri)
        } else {
            result = "未获得 NEXT 版本目录访问权限，请确认安装的是配套的 ZPCL 和 NEXT。"
        }
    }
    val message = when {
        !available -> "未检测到签名匹配的 ZPCL NEXT，请安装配套的 NEXT。"
        result != null -> result
        versions.isEmpty() && progress == null -> "当前游戏目录中没有可迁移的版本。"
        else -> null
    }
    if (message != null) {
        PclNoticeDialog(title = "迁移到 ZPCL NEXT", content = message, onDismiss = onDismiss)
        return
    }
    fun migrate(all: Boolean) {
        if (all) chosen = versions.mapTo(arrayListOf()) { it.getVersionName() }
        try {
            grant.launch(Intent().setClassName(NEXT_PACKAGE, "dev.zpcl.nextlab.VersionDirectoryActivity"))
        } catch (_: android.content.ActivityNotFoundException) {
            result = "请更新到支持自动访问版本目录的 ZPCL NEXT。"
        } catch (_: SecurityException) {
            result = "无法连接 NEXT，请检查安装包。"
        }
    }

    val busy = progress != null
    PclDialogContainer(onDismiss = onDismiss, dismissOnOutsideClick = !busy) { close ->
        PclMsgFrame(title = if (busy) "正在迁移到 ZPCL NEXT" else "选择要迁移的版本（可多选）", buttons = {
            if (busy) {
                PclMsgButton(text = "停止") { job?.cancel() }
            } else {
                PclMsgButton(text = "迁移（${chosen.size}）", colorState = PclColorState.Highlight,
                    enabled = chosen.isNotEmpty()) { migrate(false) }
                PclMsgButton(text = "全选迁移") { migrate(true) }
                PclMsgButton(text = "取消", onClick = close)
            }
        }) {
            if (busy) PclLoading(progress.orEmpty(), Modifier.fillMaxWidth())
            else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 255.dp).padding(horizontal = 15.dp)) {
                item {
                    val all = chosen.size == versions.size
                    PclListItem(title = if (all) "清空选择" else "全选（${versions.size}）",
                        info = "同名版本另存为（迁移），NEXT 中以 -migrated 标记",
                        type = PclListItemType.CheckBox, checked = all, height = 46.dp,
                        onClick = {
                            chosen = if (all) arrayListOf() else versions.mapTo(arrayListOf()) { it.getVersionName() }
                        })
                }
                items(versions.size) { index ->
                    val version = versions[index]
                    val id = version.getVersionName()
                    PclListItem(title = id, info = version.getVersionInfo()?.minecraftVersion,
                        type = PclListItemType.CheckBox, checked = id in chosen, height = 42.dp,
                        onClick = {
                            chosen = ArrayList(chosen).apply { if (!remove(id)) add(id) }
                        })
                }
            }
        }
    }
}