package com.example.myapplication.presentation.screens.clinic

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.repository.SupabaseDataRepository
import com.example.myapplication.ui.theme.MyApplicationTheme

private val ReviewsBackground = Color(0xFFF6F8FC)
private val ReviewsMuted = Color(0xFF64748B)
private val ReviewsBorder = Color(0xFFE2E8F0)
private val ReviewsStar = Color(0xFFF59E0B)

private data class ClinicReviewItem(val id: String, val patientName: String, val rating: Int, val date: String, val comment: String)

class ClinicReviewsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MyApplicationTheme { ClinicReviewsScreen { finish() } } }
    }
}

@Composable
private fun ClinicReviewsScreen(onBack: () -> Unit) {
    val reviews = remember { mutableStateListOf<ClinicReviewItem>() }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching {
            val clinicId = SupabaseDataRepository.currentClinicId()
            val rows = SupabaseDataRepository.reviews(clinicId)
            reviews.clear()
            reviews.addAll(rows.map { row ->
                ClinicReviewItem(row["id"]?.toString().orEmpty(), "مريض",
                    (row["rating"] as? Number)?.toInt() ?: row["rating"]?.toString()?.toIntOrNull() ?: 0,
                    row["created_at"]?.toString().orEmpty().take(10), row["comment"]?.toString().orEmpty())
            })
        }.onFailure { error = it.message ?: "تعذر تحميل التقييمات." }
    }
    Scaffold(containerColor = ReviewsBackground, topBar = {
        Surface(Modifier.statusBarsPadding(), color = Color.White, border = BorderStroke(0.5.dp, ReviewsBorder)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Text("→") }
                Text("تقييمات العيادة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            RatingSummaryCard(reviews)
            if (reviews.isEmpty() && error == null) Text("لا توجد تقييمات مسجلة حتى الآن.")
            reviews.forEach { ReviewCard(it) }
        }
    }
}

@Composable
private fun RatingSummaryCard(reviews: List<ClinicReviewItem>) {
    val count = reviews.size.coerceAtLeast(1)
    val average = if (reviews.isEmpty()) 0.0 else reviews.map { it.rating.toDouble() }.average()
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, ReviewsBorder)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(String.format(java.util.Locale.US, "%.1f", average), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text(reviews.size.toString() + " تقييم", style = MaterialTheme.typography.labelSmall, color = ReviewsMuted)
            }
            VerticalDivider(Modifier.height(90.dp), color = ReviewsBorder)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RatingBarRow("5★", reviews.count { it.rating == 5 }.toFloat() / count)
                RatingBarRow("4★", reviews.count { it.rating == 4 }.toFloat() / count)
                RatingBarRow("3★", reviews.count { it.rating == 3 }.toFloat() / count)
            }
        }
    }
}

@Composable
private fun RatingBarRow(label: String, progress: Float) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(24.dp), color = ReviewsMuted, style = MaterialTheme.typography.labelSmall)
        Box(Modifier.weight(1f).height(8.dp).background(Color(0xFFF1F5F9), RoundedCornerShape(50))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(ReviewsStar, RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun ReviewCard(review: ClinicReviewItem) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, ReviewsBorder)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(review.patientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(review.rating.toString() + " ★ • " + review.date, style = MaterialTheme.typography.labelSmall, color = ReviewsMuted)
            }
            Text(review.comment, style = MaterialTheme.typography.bodyMedium)
            Text("الرد على التقييم غير متاح: لا يوجد عمود رد أو سياسة UPDATE في reviews.", style = MaterialTheme.typography.labelSmall, color = ReviewsMuted)
        }
    }
}