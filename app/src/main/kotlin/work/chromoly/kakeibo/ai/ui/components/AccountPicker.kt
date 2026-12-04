package work.chromoly.kakeibo.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import work.chromoly.kakeibo.ai.core.AccountItem
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors

/**
 * 勘定科目の選択。Web の「科目選択モーダル」と同じく、種類ごとに並べて
 * 名前・コードで絞り込める。選択中の科目は左端に青い線を出す。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AccountPicker(
    accounts: List<AccountItem>,
    selectedCode: String?,
    title: String = "科目を選択",
    onDismiss: () -> Unit,
    onSelected: (AccountItem) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(accounts, query) {
        if (query.isBlank()) accounts else accounts.filter {
            it.name.contains(query, ignoreCase = true) || it.code.contains(query)
        }
    }
    val grouped = remember(filtered) {
        filtered.groupBy { it.typeName ?: "その他" }
    }

    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(KakeiboColors.SurfaceAlt)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Search, null, tint = KakeiboColors.Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = KakeiboColors.Text,
                        fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                    ),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text("科目名・コードで検索", color = KakeiboColors.Subtle, style = MaterialTheme.typography.bodyMedium)
                        }
                        inner()
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                grouped.forEach { (typeName, list) ->
                    item(key = "h-$typeName") {
                        Text(
                            typeName,
                            style = MaterialTheme.typography.labelMedium,
                            color = KakeiboColors.Muted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(KakeiboColors.SurfaceAlt)
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                    items(list, key = { it.code }) { account ->
                        AccountRow(
                            account = account,
                            selected = account.code == selectedCode,
                            onClick = { onSelected(account) },
                        )
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun AccountRow(account: AccountItem, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (selected) KakeiboColors.RowHover else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .background(if (selected) KakeiboColors.Primary else Color.Transparent)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                account.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Text(account.code, style = MaterialTheme.typography.bodySmall, color = KakeiboColors.Muted)
    }
}
