package work.chromoly.kakeibo.ai.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import work.chromoly.kakeibo.ai.core.AccountItem
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.core.FormLine
import work.chromoly.kakeibo.ai.core.JournalForm
import work.chromoly.kakeibo.ai.core.Suggestion
import work.chromoly.kakeibo.ai.core.formatAmount
import work.chromoly.kakeibo.ai.ui.components.AccountPicker
import work.chromoly.kakeibo.ai.ui.components.AlertCard
import work.chromoly.kakeibo.ai.ui.components.AlertKind
import work.chromoly.kakeibo.ai.ui.components.Badge
import work.chromoly.kakeibo.ai.ui.components.ByteThumbnail
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboCard
import work.chromoly.kakeibo.ai.ui.components.KakeiboCardHeader
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboOutlinedButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboTextButton
import work.chromoly.kakeibo.ai.ui.components.MutedText
import work.chromoly.kakeibo.ai.ui.components.PressDefaults
import work.chromoly.kakeibo.ai.ui.components.pressable
import work.chromoly.kakeibo.ai.ui.formatDate
import work.chromoly.kakeibo.ai.ui.theme.KakeiboColors
import java.time.LocalDate

private class LineState(line: FormLine) {
    var code by mutableStateOf(line.accountCode)
    var name by mutableStateOf(line.accountName)
    var debitSide by mutableStateOf(line.debit > 0L || line.credit == 0L)
    var amountText by mutableStateOf(line.amount.takeIf { it > 0 }?.toString() ?: "")

    fun toFormLine(): FormLine {
        val amount = amountText.toLongOrNull() ?: 0
        return FormLine(
            accountCode = code,
            accountName = name,
            debit = if (debitSide) amount else 0,
            credit = if (debitSide) 0 else amount,
        )
    }
}

/**
 * 下書き編集。Web の review.html と同じく「候補の切り替え → 日付・摘要 →
 * 仕訳明細」の順に並べ、下端に登録ボタンを固定する。
 */
@Composable
fun DraftEditScreen(
    draft: Draft,
    accounts: List<AccountItem>,
    today: String,
    busy: Boolean,
    loadImage: suspend (Long) -> ByteArray?,
    onSubmit: (JournalForm) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val suggestions = remember(draft.id) { draft.suggestions.orEmpty() }
    val first = remember(draft.id) {
        JournalForm.fromSuggestion(
            suggestions.firstOrNull() ?: Suggestion(),
            today,
            draft.comment,
        )
    }

    var selectedIndex by remember(draft.id) { mutableIntStateOf(0) }
    var date by remember(draft.id) { mutableStateOf(first.date) }
    var description by remember(draft.id) { mutableStateOf(first.description) }
    val lines = remember(draft.id) {
        mutableStateListOf<LineState>().apply { first.lines.forEach { add(LineState(it)) } }
    }
    var pickerFor by remember { mutableStateOf<Int?>(null) }
    var viewingImage by remember { mutableStateOf(false) }
    var image by remember(draft.id) { mutableStateOf<ByteArray?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(draft.id) { image = loadImage(draft.id) }

    fun applySuggestion(index: Int) {
        val suggestion = suggestions.getOrNull(index) ?: return
        val form = JournalForm.fromSuggestion(suggestion, today, draft.comment)
        selectedIndex = index
        date = form.date
        description = form.description
        lines.clear()
        form.lines.forEach { lines.add(LineState(it)) }
    }

    val form = JournalForm(
        date = date,
        description = description,
        lines = lines.map { it.toFormLine() },
        comment = draft.comment,
    )
    val errors = form.errors()

    Box(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (image != null) {
                KakeiboCard {
                    Box {
                        ByteThumbnail(
                            bytes = image,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clickable { viewingImage = true },
                            contentScale = ContentScale.Fit,
                        )
                        Badge(
                            "拡大",
                            KakeiboColors.Dark,
                            Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                        )
                    }
                }
            }

            if (suggestions.size > 1) {
                Column {
                    MutedText("AI の仕訳案")
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(suggestions) { index, suggestion ->
                            FilterChip(
                                selected = index == selectedIndex,
                                onClick = { applySuggestion(index) },
                                label = {
                                    Text("案${index + 1}" + if (suggestion.title.isNotBlank()) "・${suggestion.title}" else "")
                                },
                            )
                        }
                    }
                }
            }

            KakeiboCard {
                KakeiboCardHeader(
                    title = "仕訳の確認・修正",
                    badge = suggestions.getOrNull(selectedIndex)?.title?.takeIf { it.isNotBlank() },
                )
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        MutedText("日付")
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, KakeiboColors.Border, RoundedCornerShape(6.dp))
                                .pressable(scaleDown = 0.98f) {
                                    val base = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now())
                                    DatePickerDialog(
                                        context,
                                        { _, year, month, day ->
                                            date = LocalDate.of(year, month + 1, day).toString()
                                        },
                                        base.year,
                                        base.monthValue - 1,
                                        base.dayOfMonth,
                                    ).show()
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.CalendarMonth,
                                contentDescription = null,
                                tint = KakeiboColors.Muted,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(formatDate(date), style = MaterialTheme.typography.bodyLarge)
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("摘要") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            KakeiboCard {
                KakeiboCardHeader(
                    title = "仕訳明細",
                    badge = if (form.isBalanced) "一致" else "不一致",
                    badgeBackground = if (form.isBalanced) KakeiboColors.SuccessSoft else KakeiboColors.WarningSoft,
                    badgeForeground = if (form.isBalanced) KakeiboColors.SuccessInk else KakeiboColors.WarningInk,
                )
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    lines.forEachIndexed { index, line ->
                        LineEditor(
                            line = line,
                            canRemove = lines.size > 2,
                            onPickAccount = { pickerFor = index },
                            onRemove = { lines.removeAt(index) },
                        )
                    }
                    KakeiboOutlinedButton(
                        onClick = {
                            lines.add(
                                LineState(
                                    FormLine(
                                        accountCode = "",
                                        accountName = "",
                                        credit = 0,
                                    )
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("行を追加")
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("借方合計", style = MaterialTheme.typography.bodySmall, color = KakeiboColors.Muted)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "¥" + formatAmount(form.totalDebit),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("貸方合計", style = MaterialTheme.typography.bodySmall, color = KakeiboColors.Muted)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "¥" + formatAmount(form.totalCredit),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            when {
                form.isBalanced -> AlertCard(
                    "借方と貸方が一致しています。登録できます。",
                    AlertKind.SUCCESS,
                    Icons.Filled.Check,
                )
                errors.isNotEmpty() -> AlertCard(
                    errors.first(),
                    AlertKind.WARNING,
                    Icons.Outlined.WarningAmber,
                )
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            color = KakeiboColors.Card,
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                KakeiboButton(
                    onClick = { onSubmit(form) },
                    enabled = errors.isEmpty() && !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    scaleDown = PressDefaults.SCALE_LARGE,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("仕訳を登録")
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    KakeiboTextButton(onClick = { confirmDelete = true }) {
                        Text("削除", color = KakeiboColors.Danger)
                    }
                }
            }
        }

        if (busy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text("登録しています…", color = Color.White)
                }
            }
        }
    }

    pickerFor?.let { index ->
        AccountPicker(
            accounts = accounts,
            selectedCode = lines.getOrNull(index)?.code,
            onDismiss = { pickerFor = null },
            onSelected = { account ->
                lines.getOrNull(index)?.let {
                    it.code = account.code
                    it.name = account.name
                }
                pickerFor = null
            },
        )
    }

    if (viewingImage && image != null) {
        Dialog(onDismissRequest = { viewingImage = false }) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black)
                    .padding(8.dp),
            ) {
                ByteThumbnail(
                    bytes = image,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { viewingImage = false },
                    contentScale = ContentScale.Fit,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    KakeiboIconButton(onClick = { viewingImage = false }, contentColor = Color.White) {
                        Icon(Icons.Filled.Close, contentDescription = "閉じる", tint = Color.White)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("下書きを削除しますか？") },
            text = { Text("証憑画像と AI の仕訳案がサーバーからも消えます。") },
            confirmButton = {
                KakeiboTextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("削除", color = KakeiboColors.Danger) }
            },
            dismissButton = {
                KakeiboTextButton(onClick = { confirmDelete = false }) { Text("キャンセル") }
            },
        )
    }
}

@Composable
private fun LineEditor(
    line: LineState,
    canRemove: Boolean,
    onPickAccount: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, KakeiboColors.Border, RoundedCornerShape(6.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KakeiboOutlinedButton(
                onClick = onPickAccount,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    line.name.ifBlank { "-- 選択 --" },
                    color = if (line.name.isBlank()) KakeiboColors.Muted else KakeiboColors.Text,
                    maxLines = 1,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(line.code, style = MaterialTheme.typography.labelSmall, color = KakeiboColors.Muted)
            }
            if (canRemove) {
                KakeiboIconButton(onClick = onRemove) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "行を削除",
                        tint = KakeiboColors.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, KakeiboColors.Border, RoundedCornerShape(6.dp)),
            ) {
                SideButton("借方", line.debitSide) { line.debitSide = true }
                SideButton("貸方", !line.debitSide) { line.debitSide = false }
            }
            OutlinedTextField(
                value = line.amountText,
                onValueChange = { text ->
                    line.amountText = text.filter { it.isDigit() }.take(10)
                },
                singleLine = true,
                prefix = { Text("¥") },
                textStyle = TextStyle(textAlign = TextAlign.End, fontSize = 16.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SideButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(if (selected) KakeiboColors.PrimarySoft else Color.Transparent)
            .pressable(scaleDown = 0.93f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) KakeiboColors.PrimaryDark else KakeiboColors.Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
