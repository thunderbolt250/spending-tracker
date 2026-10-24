package com.emmy.spendingtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emmy.spendingtracker.data.CategoryEntity
import com.emmy.spendingtracker.data.TxType
import com.emmy.spendingtracker.data.total
import com.emmy.spendingtracker.ui.AppIcons
import com.emmy.spendingtracker.ui.CategoryBadge
import com.emmy.spendingtracker.ui.MainViewModel
import com.emmy.spendingtracker.ui.PillToggle
import com.emmy.spendingtracker.ui.theme.AppColors
import com.emmy.spendingtracker.util.Fmt
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(vm: MainViewModel, onMenu: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    val type = if (tab == 0) TxType.EXPENSE else TxType.INCOME

    val thisMonth = YearMonth.now()
    val monthTx = remember(txs) { txs.filter { Fmt.yearMonth(it.timestamp) == thisMonth } }

    Scaffold(
        containerColor = AppColors.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AppColors.Bg),
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Settings") } },
                title = { Text("Categories", fontWeight = FontWeight.SemiBold) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = CategoryEntity(name = "", type = type, color = AppColors.palette[0], iconKey = "other") },
                shape = CircleShape, containerColor = AppColors.Blue, contentColor = Color.White
            ) { Icon(Icons.Filled.Add, "Add category") }
        }
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 96.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(AppColors.Blue, AppColors.BlueDark)))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Lightbulb, null, tint = Color.White)
                    Spacer(Modifier.width(12.dp))
                    Text("M-Money payments land in Payments, transfers in Transfers. Open any record to recategorize it.", color = Color.White, fontSize = 14.sp)
                }
                Spacer(Modifier.height(16.dp))
                PillToggle(listOf("Expense", "Income"), tab, { tab = it })
                Spacer(Modifier.height(12.dp))
            }
            items(categories.filter { it.type == type }, key = { it.id }) { c ->
                val catTx = monthTx.filter { it.categoryId == c.id }
                Row(
                    Modifier.padding(vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(18.dp))
                        .clickable { editing = c }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CategoryBadge(c)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (catTx.isEmpty()) "Nothing this month" else "${catTx.size} this month",
                            color = AppColors.Muted, fontSize = 13.sp
                        )
                    }
                    Text(Fmt.money(catTx.sumOf { it.total }), color = if (type == TxType.EXPENSE) AppColors.Expense else AppColors.Income)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AppColors.Muted)
                }
            }
        }
    }

    editing?.let { c ->
        CategoryEditor(
            initial = c,
            onDismiss = { editing = null },
            onSave = { vm.saveCategory(it); editing = null },
            onDelete = if (c.id != 0L && !c.isSystem) ({ vm.deleteCategory(c); editing = null }) else null,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryEditor(
    initial: CategoryEntity,
    onDismiss: () -> Unit,
    onSave: (CategoryEntity) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var color by remember { mutableLongStateOf(initial.color) }
    var icon by remember { mutableStateOf(initial.iconKey) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = AppColors.Surface) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(if (initial.id == 0L) "New Category" else "Edit Category", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CategoryBadge(initial.copy(color = color, iconKey = icon), size = 72.dp)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(40) }, label = { Text("Name") },
                supportingText = { Text("${name.length}/40") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            if (!initial.isSystem) {
                SectionLabel("Type")
                PillToggle(listOf("Expense", "Income"), if (type == TxType.EXPENSE) 0 else 1, { type = if (it == 0) TxType.EXPENSE else TxType.INCOME })
            }
            SectionLabel("Color")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(AppColors.palette) { p ->
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Color(p))
                            .border(3.dp, if (p == color) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable { color = p },
                        contentAlignment = Alignment.Center
                    ) { if (p == color) Icon(Icons.Filled.Check, null, tint = Color.White) }
                }
            }
            SectionLabel("Icon")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(AppIcons.all.keys.toList()) { k ->
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (k == icon) Color(color).copy(alpha = 0.25f) else AppColors.SurfaceHigh)
                            .border(2.dp, if (k == icon) Color(color) else Color.Transparent, RoundedCornerShape(14.dp))
                            .clickable { icon = k },
                        contentAlignment = Alignment.Center
                    ) { Icon(AppIcons.of(k), null, tint = if (k == icon) Color(color) else Color(0xFFD7DCE4)) }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onDelete != null) {
                    Button(
                        onClick = onDelete, modifier = Modifier.height(56.dp), shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Expense.copy(alpha = 0.18f))
                    ) { Icon(Icons.Filled.Delete, "Delete", tint = AppColors.Expense) }
                }
                Button(
                    onClick = { if (name.isNotBlank()) onSave(initial.copy(name = name.trim(), type = type, color = color, iconKey = icon)) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Blue)
                ) {
                    Icon(Icons.Filled.Check, null); Spacer(Modifier.width(8.dp)); Text("Save", fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
