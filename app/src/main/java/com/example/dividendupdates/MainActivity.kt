package com.example.dividendupdates

import android.Manifest
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.dividendupdates.ui.theme.DividendUpdatesTheme
import com.google.firebase.messaging.FirebaseMessaging
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date
import android.content.Intent
import android.net.Uri
import java.io.Serializable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.wrapContentWidth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPostNotificationsPermissionIfNeeded()
        FirebaseMessaging.getInstance().subscribeToTopic("corporate_actions")
        enableEdgeToEdge()
        setContent {
            DividendUpdatesTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    DividendApp(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

private fun ComponentActivity.requestPostNotificationsPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return
    }
    val permission = Manifest.permission.POST_NOTIFICATIONS
    if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
        ActivityCompat.requestPermissions(this, arrayOf(permission), 1001)
    }
}

data class CorporateAction(
    val title: String = "",
    val source: String = "",
    val link: String = "",
    val publishedAt: Date? = null,
    val publishedAtText: String = ""
) : Serializable

@Composable
fun DividendApp(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "dividendList", modifier = modifier) {
        composable("dividendList") {
            CorporateActionsList(navController = navController)
        }
        composable("debug") {
            DebugScreen(navController = navController)
        }
        composable("dividendDetail") {
            val action = navController.previousBackStackEntry
                ?.savedStateHandle
                ?.get<CorporateAction>("action")
            if (action != null) {
                CorporateActionDetail(action = action)
            }
        }
    }
}

@Composable
fun CorporateActionsList(navController: NavController, modifier: Modifier = Modifier) {
    val formatter = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Corporate Actions")
            Text(
                text = "Debug",
                modifier = Modifier.clickable { navController.navigate("debug") }
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Card(modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = "Waiting for corporate action notifications.")
                        Text(text = "Use Debug to send a test push.")
                    }
                }
            }
        }
    }
}

@Composable
fun CorporateActionRow(
    action: CorporateAction,
    navController: NavController,
    formatter: SimpleDateFormat
) {
    Card(modifier = Modifier
        .padding(8.dp)
        .fillMaxWidth()
        .clickable {
            navController.currentBackStackEntry?.savedStateHandle?.set("action", action)
            navController.navigate("dividendDetail")
        }) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = action.title)
            Text(text = "Source: ${action.source}")
            val dateText = action.publishedAt?.let { formatter.format(it) }
                ?: action.publishedAtText
            if (dateText.isNotBlank()) {
                Text(text = "Published: $dateText")
            }
        }
    }
}

@Composable
fun CorporateActionDetail(action: CorporateAction) {
    val formatter = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val dateText = action.publishedAt?.let { formatter.format(it) } ?: action.publishedAtText
    val context = androidx.compose.ui.platform.LocalContext.current

    Card(modifier = Modifier.padding(8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = action.title)
            Text(text = "Source: ${action.source}")
            if (dateText.isNotBlank()) {
                Text(text = "Published: $dateText")
            }
            if (action.link.isNotBlank()) {
                Text(
                    text = "Open Link",
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clickable {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(action.link))
                            context.startActivity(intent)
                        }
                )
            }
        }
    }
}

@Composable
fun DebugScreen(navController: NavController) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("Loading...") }
    var topicStatus by remember { mutableStateOf("Subscribing...") }
    val context = androidx.compose.ui.platform.LocalContext.current

    DisposableEffect(Unit) {
        FirebaseMessaging.getInstance().token
            .addOnCompleteListener { task ->
                token = if (task.isSuccessful) task.result else "Token fetch failed"
            }
        FirebaseMessaging.getInstance()
            .subscribeToTopic("corporate_actions")
            .addOnCompleteListener { task ->
                topicStatus = if (task.isSuccessful) "Subscribed" else "Subscribe failed"
            }
        onDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Debug")
            Text(
                text = "Back",
                modifier = Modifier.clickable { navController.popBackStack() }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "Topic Status: $topicStatus")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    topicStatus = "Subscribing..."
                    FirebaseMessaging.getInstance()
                        .subscribeToTopic("corporate_actions")
                        .addOnCompleteListener { task ->
                            topicStatus = if (task.isSuccessful) "Subscribed" else "Subscribe failed"
                        }
                }
            ) {
                Text(text = "Resubscribe")
            }
            Button(
                modifier = Modifier.weight(1f),
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APP_NOTIFICATION_SETTINGS
                    ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    context.startActivity(intent)
                }
            ) {
                Text(text = "Notification Settings")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = "FCM Token:")
        Text(text = token)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            modifier = Modifier.wrapContentWidth(),
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("FCM Token", token)
                clipboard.setPrimaryClip(clip)
                scope.launch { snackbarHostState.showSnackbar("Token copied") }
            }
        ) {
            Text(text = "Copy Token")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = "Test notifications are sent by GitHub Actions.")
        Text(text = "Use workflow_dispatch in GitHub to trigger.")
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(top = 16.dp))
    }
}

@Preview(showBackground = true)
@Composable
fun DividendListPreview() {
    DividendUpdatesTheme {
        val navController = rememberNavController()
        CorporateActionsList(navController = navController)
    }
}
