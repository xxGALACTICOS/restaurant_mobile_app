package com.example.myapplication.presentation.screens.patient

import android.content.Intent
import android.os.Bundle
import com.example.myapplication.presentation.viewmodels.patient.PatientDataViewModel
import com.example.myapplication.data.repository.PatientRepositories
import com.example.myapplication.data.repository.SupabaseAuthRepository
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.presentation.components.*
import com.example.myapplication.presentation.navigation.AgentFlutterLauncher
import com.example.myapplication.presentation.screens.auth.LoginActivity
import com.example.myapplication.presentation.screens.auth.ForgotPasswordActivity
import com.example.myapplication.ui.theme.*

class PatientProfileActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                PatientProfileScreen(onBack = { finish() }, onOpen = { label ->
                    if (label == "المساعد") {
                        AgentFlutterLauncher.launchPatientAssistant(this)
                        return@PatientProfileScreen
                    }
                    val target = when (label) {
                        "المعلومات الشخصية" -> EditPatientProfileActivity::class.java
                        "حجوزاتي" -> MyAppointmentsActivity::class.java
                        "العيادات المفضلة" -> FavoritesActivity::class.java
                        "تغيير كلمة المرور" -> ForgotPasswordActivity::class.java
                        "العيادات" -> ClinicSearchActivity::class.java
                        "الرئيسية" -> PatientHomeActivity::class.java
                        else -> null
                    }
                    if (target != null) {
                        val intent = Intent(this, target)
                        if (label == "الرئيسية") intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        startActivity(intent)
                    } else Toast.makeText(this, "الخاصية غير متاحة حالياً في قاعدة البيانات الحالية.", Toast.LENGTH_SHORT).show()
                }, onLogout = {
                    SupabaseAuthRepository.clearLocalSession()
                    startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                })
            }
        }
    }
}

@Composable
fun PatientProfileScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onLogout: () -> Unit, dataVm: PatientDataViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    RefreshBookingsOnReturn()
    var logout by remember { mutableStateOf(false) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background,
        topBar = { Column(Modifier.statusBarsPadding()) { AppTopBar("حسابي", onBack = onBack) } },
        bottomBar = {
            NavigationBar {
                listOf("الرئيسية", "العيادات", "حجوزاتي", "المساعد", "حسابي").forEachIndexed { i, label ->
                    NavigationBarItem(i == 4, { if (i != 4) onOpen(label) }, icon = { Icon(patientNavIcons[i], null) }, label = { Text(label) })
                }
            }
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.Medium),
            verticalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
            AppBadge("حساب المريض")
            AppCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.Medium)) {
                    PatientAvatar(dataVm.name)
                    Column(Modifier.weight(1f)) {
                        Text(dataVm.name, style = MaterialTheme.typography.titleLarge)
                        Text(dataVm.phone)
                        Text(dataVm.email, style = MaterialTheme.typography.bodySmall)
                    }
                }
                AppButton("تعديل الملف الشخصي", { onOpen("المعلومات الشخصية") }, Modifier.fillMaxWidth(), outlined = true)
            }
            AppCard(Modifier.fillMaxWidth()) {
                listOf("المعلومات الشخصية", "حجوزاتي", "العيادات المفضلة", "إعدادات الإشعارات", "تغيير كلمة المرور", "المساعدة والدعم").forEachIndexed { index, label ->
                    if (index > 0) HorizontalDivider()
                    Row(Modifier.fillMaxWidth().clickable { onOpen(label) }.padding(vertical = Dimens.Small), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label)
                        Icon(Icons.Outlined.ChevronLeft, null)
                    }
                }
            }
            Button(onClick = { logout = true }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                Text("تسجيل الخروج")
            }
        }
    }
    if (logout) AlertDialog(onDismissRequest = { logout = false }, title = { Text("تسجيل الخروج") },
        text = { Text("هل تريد العودة إلى شاشة تسجيل الدخول؟") },
        confirmButton = { TextButton(onClick = onLogout) { Text("تسجيل الخروج") } },
        dismissButton = { TextButton(onClick = { logout = false }) { Text("رجوع") } })
}

@Composable
fun PatientAvatar(name: String, modifier: Modifier = Modifier,
    path: String? = com.example.myapplication.data.repository.SupabaseProfileRepository.imageUri) {
    val photo = com.example.myapplication.data.repository.rememberPhoto(path, false)
    Surface(modifier.size(72.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            if (photo != null) androidx.compose.foundation.Image(photo, "الصورة الشخصية", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Text(name.trim().take(1), style = MaterialTheme.typography.headlineLarge)
        }
    }
}
