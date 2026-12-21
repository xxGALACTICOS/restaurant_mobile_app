package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.ClinicFinanceMockRepository
import com.example.myapplication.data.repository.ClinicFinancialTransaction
import com.example.myapplication.data.repository.FinanceTransactionType
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.core.InputValidation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AddFinancialTransactionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialType = if (intent.getStringExtra("transaction_type") == "EXPENSE")
            FinanceTransactionType.EXPENSE else FinanceTransactionType.INCOME
        setContent {
            MyApplicationTheme {
                AddFinancialTransactionScreen(
                    initialType = initialType,
                    onBack = { finish() },
                    onSave = { transaction, onComplete ->
                        lifecycleScope.launch {
                            try {
                                ClinicFinanceMockRepository.addTransactionRemote(transaction)
                                Toast.makeText(this@AddFinancialTransactionActivity, "تم حفظ المعاملة بنجاح", Toast.LENGTH_SHORT).show()
                                onComplete(null)
                                finish()
                            } catch (error: Exception) {
                                val message = error.message ?: "تعذر حفظ المعاملة"
                                onComplete(message)
                                Toast.makeText(this@AddFinancialTransactionActivity, message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFinancialTransactionScreen(
    initialType: FinanceTransactionType,
    onBack: () -> Unit,
    onSave: (ClinicFinancialTransaction, (String?) -> Unit) -> Unit
) {
    var type by remember { mutableStateOf(initialType) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var paymentMethod by remember { mutableStateOf("نقداً") }
    var description by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    val incomeCategories = listOf("كشف طبي", "إجراء طبي / جلسة", "أخرى")
    val expenseCategories = listOf("مستلزمات طبية", "إيجار ومرافق", "أخرى")
    val categories = if (type == FinanceTransactionType.INCOME) incomeCategories else expenseCategories

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("إضافة معاملة مالية") },
                navigationIcon = { TextButton(onClick = onBack) { Text("رجوع") } }
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Button(
                    onClick = {
                        if (saving) return@Button
                        val parsedAmount = amount.trim().toDoubleOrNull()
                        amountError = if (!InputValidation.isValidPositiveAmount(amount, 99_999_999.99)) "أدخل مبلغاً صحيحاً أكبر من صفر" else null
                        categoryError = if (category !in categories) "اختر تصنيفاً صحيحاً" else null
                        val validDate = InputValidation.isValidIsoDate(date)
                        dateError = if (!validDate) "\u0623\u062f\u062e\u0644 \u062a\u0627\u0631\u064a\u062e\u0627\u064b \u0635\u062d\u064a\u062d\u0627\u064b \u0628\u0635\u064a\u063a\u0629 YYYY-MM-DD" else null
                        if (amountError == null && categoryError == null && dateError == null && parsedAmount != null) {
                            saving = true
                            saveError = null
                            onSave(
                                ClinicFinancialTransaction(
                                    type = type,
                                    amount = parsedAmount,
                                    category = category,
                                    date = date.trim(),
                                    paymentMethod = paymentMethod,
                                    description = description.trim().take(200),
                                    notes = notes.trim().take(1000)
                                )
                            ) { error ->
                                saving = false
                                saveError = error
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !saving
                ) { Text(if (saving) "جارٍ الحفظ..." else "حفظ المعاملة") }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("نوع المعاملة", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(FinanceTransactionType.INCOME, FinanceTransactionType.EXPENSE).forEach { option ->
                    FilterChip(
                        selected = type == option,
                        onClick = {
                            type = option
                            category = ""
                            categoryError = null
                        },
                        label = { Text(if (option == FinanceTransactionType.INCOME) "إيراد (+)" else "مصروف (-)") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            OutlinedTextField(
                value = amount, onValueChange = { amount = it.take(16); amountError = null; saveError = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("المبلغ (ج.م)") },
                placeholder = { Text("أدخل المبلغ") }, singleLine = true,
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                )
            )

            ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                OutlinedTextField(
                    value = category, onValueChange = {}, readOnly = true,
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    label = { Text("التصنيف") }, placeholder = { Text("اختر التصنيف") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    isError = categoryError != null,
                    supportingText = categoryError?.let { { Text(it) } }
                )
                ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                    categories.forEach { item ->
                        DropdownMenuItem(text = { Text(item) }, onClick = {
                            category = item
                            categoryExpanded = false
                            categoryError = null
                        })
                    }
                }
            }

            OutlinedTextField(
                value = date, onValueChange = { date = it.take(10); dateError = null; saveError = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("التاريخ") },
                placeholder = { Text("YYYY-MM-DD") }, singleLine = true,
                isError = dateError != null,
                supportingText = dateError?.let { { Text(it) } }
            )

            Text("طريقة الدفع", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("نقداً", "بطاقة بنكية", "محفظة إلكترونية").forEach { method ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = paymentMethod == method, onClick = { paymentMethod = method })
                        Text(method)
                    }
                }
            }

            OutlinedTextField(
                value = description, onValueChange = { description = it.take(200) },
                modifier = Modifier.fillMaxWidth(), label = { Text("الوصف") },
                placeholder = { Text("اكتب وصف المعاملة") }, singleLine = true
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it.take(1000) },
                modifier = Modifier.fillMaxWidth(), label = { Text("ملاحظات (اختياري)") },
                placeholder = { Text("أضف أي تفاصيل إضافية") }, minLines = 3
            )
        }
    }
}
