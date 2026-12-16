package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.MyApplicationTheme

class ClinicSupportActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        Surface(modifier = Modifier.statusBarsPadding(), color = MaterialTheme.colorScheme.surface) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "رجوع")
                                }
                                Text("الدعم والمساعدة", modifier = Modifier.padding(top = 12.dp),
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                ) { padding ->
                    Column(
                        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("مركز مساعدة ClinicCare", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("هنا هتلاقي إجابات سريعة تساعدك في إدارة العيادة واستخدام الشاشات.")
                            }
                        }
                        SupportQuestion("إزاي أضيف موعد جديد؟",
                            "افتح شاشة الحجوزات، واضغط على زر إضافة موعد، ثم أدخل بيانات المريض والتاريخ والفترة المناسبة.")
                        SupportQuestion("إزاي أعدّل بيانات العيادة؟",
                            "من شاشة المزيد افتح الإعدادات، عدّل البيانات المطلوبة، ثم اضغط حفظ التعديلات.")
                        SupportQuestion("إزاي أغيّر مواعيد العمل؟",
                            "من شاشة المزيد افتح مواعيد العمل والطاقة الاستيعابية، حدّد الأيام وساعات العمل وفترة الراحة، ثم احفظ.")
                        SupportQuestion("إزاي أراجع الإيرادات والمصروفات؟",
                            "افتح شاشة المالية لاختيار الفترة ومراجعة الإجماليات، أو افتح المعاملات لعرض التفاصيل.")
                        SupportQuestion("هل البيانات محفوظة على الإنترنت؟",
                            "النسخة الحالية تجريبية، وبيانات العيادة والإعدادات والمعاملات تُستخدم محلياً على الجهاز.")
                        Text("لو واجهت مشكلة، راجع البيانات المدخلة وإعدادات مواعيد العمل أولاً.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SupportQuestion(question: String, answer: String) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
