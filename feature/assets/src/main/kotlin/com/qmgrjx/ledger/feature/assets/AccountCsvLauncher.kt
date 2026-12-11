package com.qmgrjx.ledger.feature.assets

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun rememberAccountCsvExport(viewModel: AccountDetailViewModel): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) {
            viewModel.cancelCsvExport()
        } else scope.launch {
            try {
                val count = viewModel.exportSelectedCsv {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "无法打开所选保存位置" }
                }
                Toast.makeText(context, "已保存 $count 笔流水", Toast.LENGTH_SHORT).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, "导出未完成，请换一个位置重试", Toast.LENGTH_LONG).show()
            }
        }
    }
    return {
        val name = viewModel.prepareCsvExport()
        if (name != null) launcher.launch(name)
        else Toast.makeText(context, "请等流水加载完成后再导出", Toast.LENGTH_SHORT).show()
    }
}
