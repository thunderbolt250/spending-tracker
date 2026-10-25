package com.emmy.spendingtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emmy.spendingtracker.data.AccountEntity
import com.emmy.spendingtracker.data.CategoryEntity
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.isIncome
import com.emmy.spendingtracker.data.total
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.ui.theme.cardStyles
import com.emmy.spendingtracker.util.Fmt

data class Totals(val income: Long, val expense: Long) {
    val net get() = income - expense
}

fun List<TransactionEntity>.totals(): Totals =
    Totals(filter { it.isIncome }.sumOf { it.total }, filter { !it.isIncome }.sumOf { it.total })

@Composable
fun CategoryBadge(category: CategoryEntity?, size: Dp = 44.dp) {
    val color = category?.let { Color(it.color) } ?: AppColors.Muted
    Box(
        Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(AppIcons.of(category?.iconKey), null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun TransactionRow(tx: TransactionEntity, category: CategoryEntity?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryBadge(category)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(tx.title, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color(0xFFD7DCE4))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.dateTime(tx.timestamp), fontSize = 13.sp, color = AppColors.Muted)
                if (tx.smsKey != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "MoMo", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Gold,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(AppColors.Gold.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Text(category?.name ?: "Uncategorized", fontSize = 12.sp, color = AppColors.Muted.copy(alpha = 0.7f))
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Fmt.signed(tx.total, tx.isIncome), fontSize = 16.sp,
                color = if (tx.isIncome) AppColors.Income else AppColors.Expense
            )
            if (tx.fee > 0) Text("incl. ${Fmt.number(tx.fee)} fee", fontSize = 11.sp, color = AppColors.Muted)
        }
    }
}

@Composable
fun AccountCard(
    account: AccountEntity,
    totals: Totals,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val style = cardStyles[account.style.mod(cardStyles.size)]
    val c = style.content
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(style.start, style.end)))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
    ) {
        // Decorative circles like the original design
        Box(Modifier.align(Alignment.TopEnd).offset(x = 80.dp, y = (-50).dp).size(180.dp).clip(CircleShape).background(c.copy(alpha = 0.06f)))
        Box(Modifier.align(Alignment.TopEnd).offset(x = 50.dp, y = 150.dp).size(120.dp).clip(CircleShape).background(c.copy(alpha = 0.05f)))
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(account.name, color = c, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                trailing?.invoke()
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) { Icon(AppIcons.of(account.iconKey), null, tint = c) }
            }
            Spacer(Modifier.height(12.dp))
            Text("Balance", color = c.copy(alpha = 0.75f), fontSize = 14.sp)
            FitText(Fmt.money(totals.net), 36.sp, color = c, fontWeight = FontWeight.Bold)
            if (footnote != null) Text(footnote, color = c.copy(alpha = 0.75f), fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MiniStat("Income", totals.income, true, c, Modifier.weight(1f))
                MiniStat("Expense", totals.expense, false, c, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Long, income: Boolean, content: Color, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(content.copy(alpha = 0.12f))
            .border(1.dp, content.copy(alpha = 0.15f), RoundedCornerShape(16.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(content.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (income) Icons.AutoMirrored.Filled.CallReceived else Icons.AutoMirrored.Filled.CallMade, null,
                tint = if (income) AppColors.Income else AppColors.Expense, modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, color = content.copy(alpha = 0.75f), fontSize = 12.sp)
            FitText(Fmt.money(value), 14.sp, color = content, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Pill-style segmented toggle used across screens. */
@Composable
fun PillToggle(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF1C1F25))
            .border(1.dp, AppColors.Border, RoundedCornerShape(18.dp)).padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (sel) AppColors.Blue else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (sel) Color.White else AppColors.Muted, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
fun SummaryBox(label: String, value: Long, income: Boolean, modifier: Modifier = Modifier) {
    val color = if (income) AppColors.Income else AppColors.Expense
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.22f), RoundedCornerShape(18.dp)).padding(16.dp)
    ) {
        Text((if (income) "↑ " else "↓ ") + label, color = AppColors.Muted, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        FitText(Fmt.money(value), 22.sp, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Badge(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** Single-line text that shrinks its font until it fits, instead of cutting digits off. */
@Composable
fun FitText(
    text: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
) {
    var size by remember(text, fontSize) { mutableStateOf(fontSize) }
    var fits by remember(text, fontSize) { mutableStateOf(false) }
    Text(
        text, modifier.drawWithContent { if (fits) drawContent() },
        color = color, fontSize = size, fontWeight = fontWeight, maxLines = 1, softWrap = false,
        onTextLayout = { r -> if (r.didOverflowWidth && size.value > 8f) size *= 0.9f else fits = true }
    )
}
