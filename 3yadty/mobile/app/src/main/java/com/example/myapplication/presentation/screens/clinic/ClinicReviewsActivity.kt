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
import com.example.myapplication.ui.theme.MyApplicationTheme

private val ReviewsPrimary = Color(0xFF0D9488)
private val ReviewsBackground = Color(0xFFF6F8FC)
private val ReviewsMuted = Color(0xFF64748B)
private val ReviewsBorder = Color(0xFFE2E8F0)
private val ReviewsStar = Color(0xFFF59E0B)

private data class ClinicReviewItem(
    val id: Int,
    val patientName: String,
    val rating: String,
    val date: String,
    val comment: String,
    val response: String? = null
)

class ClinicReviewsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                ClinicReviewsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
private fun ClinicReviewsScreen(onBack: () -> Unit) {
    val reviews = remember {
        mutableStateListOf(
            ClinicReviewItem(
                id = 1,
                patientName = "منى عادل",
                rating = "5.0",
                date = "14 ديسمبر",
                comment = "دكتور ممتاز ومواعيد الدور في التطبيق دقيقة جداً، شكراً لحسن الاستقبال."
            ),
            ClinicReviewItem(
                id = 2,
                patientName = "طارق نبيل",
                rating = "4.5",
                date = "10 ديسمبر",
                comment = "العيادة نظيفة والتنظيم ممتاز، لكن وقت الانتظار كان أطول بـ 10 دقائق.",
                response = "شكراً لتقييمك يا أستاذ طارق، ونعمل دائماً على تقليل وقت الانتظار."
            )
        )
    }
    var selectedReview by remember { mutableStateOf<ClinicReviewItem?>(null) }
    var replyText by remember { mutableStateOf("") }

    Scaffold(
        containerColor = ReviewsBackground,
        topBar = {
            Surface(
                modifier = Modifier.statusBarsPadding(),
                color = Color.White,
                border = BorderStroke(0.5.dp, ReviewsBorder)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Text("→", color = Color(0xFF0F172A), style = MaterialTheme.typography.headlineSmall)
                    }
                    Text("تقييمات العيادة", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            RatingSummaryCard()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reviews.forEach { review ->
                    ReviewCard(review = review, onReply = {
                        selectedReview = review
                        replyText = review.response.orEmpty()
                    })
                }
            }
        }
    }

    selectedReview?.let { review ->
        AlertDialog(
            onDismissRequest = { selectedReview = null },
            title = { Text("الرد على تقييم " + review.patientName) },
            text = {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("اكتب رد العيادة...") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val index = reviews.indexOfFirst { it.id == review.id }
                        if (index >= 0 && replyText.isNotBlank()) {
                            reviews[index] = reviews[index].copy(response = replyText.trim())
                        }
                        selectedReview = null
                    },
                    enabled = replyText.isNotBlank()
                ) { Text("حفظ الرد") }
            },
            dismissButton = {
                TextButton(onClick = { selectedReview = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun RatingSummaryCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, ReviewsBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("4.8", style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                Text("124 تقييم", style = MaterialTheme.typography.labelSmall, color = ReviewsMuted)
            }
            VerticalDivider(modifier = Modifier.height(92.dp), color = ReviewsBorder)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                RatingBarRow(label = "5★", progress = 0.82f)
                RatingBarRow(label = "4★", progress = 0.14f)
                RatingBarRow(label = "3★", progress = 0.04f)
            }
        }
    }
}

@Composable
private fun RatingBarRow(label: String, progress: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, modifier = Modifier.width(24.dp), color = ReviewsMuted,
            style = MaterialTheme.typography.labelSmall)
        Box(modifier = Modifier.weight(1f).height(8.dp)
            .background(Color(0xFFF1F5F9), RoundedCornerShape(50))) {
            Box(modifier = Modifier.fillMaxWidth(progress).fillMaxHeight()
                .background(ReviewsStar, RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun ReviewCard(review: ClinicReviewItem, onReply: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, ReviewsBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(review.patientName, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                Text(review.rating + " ★ • " + review.date, style = MaterialTheme.typography.labelSmall,
                    color = ReviewsMuted)
            }
            Text(review.comment, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF0F172A))

            if (review.response.isNullOrBlank()) {
                TextButton(onClick = onReply, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("↩  الرد على التقييم", color = Color(0xFF0F766E))
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()
                    .background(Color(0xFFF8FAFC), RoundedCornerShape(8.dp)).padding(10.dp)) {
                    Text("رد العيادة:", style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF0F766E), fontWeight = FontWeight.SemiBold)
                    Text(review.response, style = MaterialTheme.typography.bodySmall, color = Color(0xFF0F172A))
                    TextButton(onClick = onReply, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                        Text("تعديل الرد", color = ReviewsPrimary)
                    }
                }
            }
        }
    }
}
