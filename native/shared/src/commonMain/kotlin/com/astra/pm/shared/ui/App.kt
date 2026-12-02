package com.astra.pm.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.pm.shared.model.DashboardOverview
import com.astra.pm.shared.model.ProjectDto
import com.astra.pm.shared.net.ApiClient
import com.astra.pm.shared.net.Session
import kotlinx.coroutines.launch

val AstraPrimary = Color(0xFF4F46E5)
val AstraPrimaryDark = Color(0xFF3730A3)
val AstraBackground = Color(0xFFF5F6FA)
val AstraTextMuted = Color(0xFF94A3B8)

private val AstraColors = lightColorScheme(
    primary = AstraPrimary,
    onPrimary = Color.White,
    background = AstraBackground,
    surface = Color.White,
)

@Composable
fun AstraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AstraColors, content = content)
}

/**
 * 全 App 入口。Android 从 BuildConfig 传 baseUrl，iOS 从 Info.plist 或常量传。
 * 所有界面都写在 commonMain，两端共用同一套 Compose 代码。
 */
@Composable
fun AppRoot(apiBaseUrl: String = "http://117.73.22.90:8080/api") {
    val session = remember { Session() }
    val api = remember { ApiClient(apiBaseUrl, session) }
    var loggedIn by remember { mutableStateOf(false) }
    var userName by remember { mutableStateOf("") }

    Surface(color = AstraBackground, modifier = Modifier.fillMaxSize()) {
        if (loggedIn) {
            HomeScreen(
                api = api,
                userName = userName,
                onLogout = {
                    session.token = null
                    session.workspaceId = null
                    loggedIn = false
                    userName = ""
                },
            )
        } else {
            LoginScreen(
                apiBaseUrl = apiBaseUrl,
                onLogin = { email, password ->
                    val res = api.login(email, password)
                    session.token = res.token
                    session.workspaceId = res.workspaces.firstOrNull()?.id
                    userName = res.user.displayName
                    loggedIn = true
                },
            )
        }
    }
}

@Composable
private fun LoginScreen(
    apiBaseUrl: String,
    onLogin: suspend (String, String) -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(AstraPrimary, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("A", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Text("Astra PM", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Kotlin Multiplatform · 原生双端", color = AstraTextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("邮箱") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                error = null
                loading = true
                scope.launch {
                    try {
                        onLogin(email.trim(), password)
                    } catch (e: Exception) {
                        error = e.message ?: "登录失败"
                    } finally {
                        loading = false
                    }
                }
            },
            enabled = !loading && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AstraPrimary),
        ) {
            if (loading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("登录", fontSize = 15.sp)
        }

        Spacer(Modifier.height(12.dp))
        Text("后端：$apiBaseUrl", color = AstraTextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun HomeScreen(api: ApiClient, userName: String, onLogout: () -> Unit) {
    var overview by remember { mutableStateOf<DashboardOverview?>(null) }
    val projects = remember { mutableStateListOf<ProjectDto>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        try {
            overview = api.overview()
            projects.clear()
            projects.addAll(api.projects().items)
        } catch (e: Exception) {
            error = e.message ?: "加载失败"
        } finally {
            loading = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(AstraPrimaryDark)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Column {
                Text(
                    "你好，$userName",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text("Astra PM · 原生客户端", color = Color(0xFFC7D2FE), fontSize = 12.sp)
            }
            TextButton(onClick = onLogout, modifier = Modifier.align(Alignment.CenterEnd)) {
                Text("退出", color = Color(0xFFE0E7FF), fontSize = 12.sp)
            }
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("加载失败：$error", color = MaterialTheme.colorScheme.error)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("项目", overview?.projectCount ?: 0, Modifier.weight(1f))
                        MetricCard("进行中", overview?.openTaskCount ?: 0, Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("已逾期", overview?.overdueCount ?: 0, Modifier.weight(1f), danger = true)
                        MetricCard("我的待办", overview?.myOpenTaskCount ?: 0, Modifier.weight(1f))
                    }
                }
                item {
                    Text(
                        "项目",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(projects) { project ->
                    ProjectCard(project)
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: Int, modifier: Modifier = Modifier, danger: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                value.toString(),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (danger) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurface,
            )
            Text(label, fontSize = 11.sp, color = AstraTextMuted)
        }
    }
}

@Composable
private fun ProjectCard(project: ProjectDto) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(AstraPrimary, CircleShape),
                )
                Spacer(Modifier.size(6.dp))
                Text(project.key, fontSize = 11.sp, color = AstraTextMuted)
                Spacer(Modifier.weight(1f))
                Text("${project.progress}%", fontSize = 11.sp, color = AstraTextMuted)
            }
            Spacer(Modifier.height(6.dp))
            Text(project.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val description = project.description
            if (!description.isNullOrBlank()) {
                Text(description, fontSize = 12.sp, color = AstraTextMuted)
            }
            Spacer(Modifier.height(6.dp))
            Text("${project.doneCount}/${project.taskCount} 个任务已完成", fontSize = 11.sp, color = AstraTextMuted)
        }
    }
}
